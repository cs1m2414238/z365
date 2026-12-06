package com.z365.coreapi.questions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.z365.coreapi.questions.QuestionModel.*;

@SpringBootTest(properties={"z365.integrations.sync-enabled=false","services.runner.token="})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Sql(statements="CREATE TABLE IF NOT EXISTS users (id VARCHAR(36) PRIMARY KEY,username VARCHAR(50))",executionPhase=Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts={"classpath:db/migration/V6__question_studio.sql","classpath:db/migration/V7__question_sources_and_verification.sql"}, executionPhase=Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class QuestionWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;
    @BeforeEach void clearOwnQuestionFixtures() {
        db.update("UPDATE studio_questions SET published_version_id=NULL");
        db.update("DELETE FROM question_submissions");db.update("DELETE FROM question_audit");
        db.update("DELETE FROM question_versions");db.update("DELETE FROM studio_questions");
    }

    static Definition definition() {
        return new Definition(Type.COMPREHENSION,Difficulty.EASY,"Reading a cache lookup","Read the code and explain the fallback.",
            List.of("JavaScript","Caching"),List.of(),Map.of(),"return cache.get(key) ?? load(key);",
            List.of(new Prompt("fallback","When is load called?",Format.SINGLE_CHOICE,
                    List.of(new Choice("missing","When the cached value is null or undefined"),new Choice("always","On every lookup")),
                    List.of("missing"),2),
                new Prompt("operator","Name the operator.",Format.SHORT_TEXT,List.of(),
                    List.of("nullish coalescing","PRIVATE_ACCEPTED_ALIAS"),1)),
            List.of(),Map.of(),List.of(new FailureCase("confuses fallback with eager loading",
                Map.of("fallback",List.of("always"),"operator",List.of("logical or")),"","")),
            "The fallback runs only for null or undefined; other falsy cached values are retained.",1000,128,false);
    }
    JsonNode create(Definition d) throws Exception {
        return body(mvc.perform(post("/api/v1/studio/questions").with(user("author").roles("AUTHOR")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(d))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }
    JsonNode body(String raw) { return json.readTree(raw).path("data"); }
    JsonNode action(JsonNode v,String action,String role,String user) throws Exception {
        String route=action.equals("validate") ? "/validate" : "/actions/"+action;
        return body(mvc.perform(post("/api/v1/studio/versions/"+v.path("id").asText()+route).with(user(user).roles(role)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new ActionRequest(v.path("revision").asInt(),"Reviewed all reference checks and learner-facing content."))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
    JsonNode publish() throws Exception {
        JsonNode v=create(definition());
        v=action(v,"validate","AUTHOR","author");
        assertThat(v.path("status").asText()).isEqualTo("VALIDATED");
        v=action(v,"request-review","AUTHOR","author");
        return action(v,"publish","REVIEWER","reviewer");
    }
    Answer answer(String version,boolean correct) {
        return new Answer(version,Map.of("fallback",List.of(correct ? "missing" : "always"),
            "operator",List.of(correct ? "  NULLISH   COALESCING  " : "logical or")),"","");
    }
    JsonNode submit(JsonNode v,boolean correct,String key) throws Exception {
        return body(mvc.perform(post("/api/v1/questions/"+v.path("questionId").asText()+"/submissions")
            .with(user("learner").roles("USER")).with(csrf()).header("Idempotency-Key",key)
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(answer(v.path("id").asText(),correct))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }
    @Test void completesTheRealWorkflowWithoutLeakingAnswersAndRetainsHistoricalResults() throws Exception {
        JsonNode v=publish();
        String question=v.path("questionId").asText(), version=v.path("id").asText();
        String publicBody=mvc.perform(get("/api/v1/questions/"+question)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(publicBody).doesNotContain("acceptedAnswers","referenceSolutions","failureCases","PRIVATE_ACCEPTED_ALIAS");
        JsonNode wrong=submit(v,false,"wrong_"+UUID.randomUUID());
        assertThat(wrong.path("result").path("score").asInt()).isZero();
        String key="pass_"+UUID.randomUUID();
        JsonNode accepted=submit(v,true,key);
        assertThat(accepted.path("result").path("verdict").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.path("result").path("score").asInt()).isEqualTo(100);
        assertThat(submit(v,true,key).path("id").asText()).isEqualTo(accepted.path("id").asText());
        mvc.perform(post("/api/v1/questions/"+question+"/submissions").with(user("learner").roles("USER")).with(csrf())
            .header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(answer(version,false))))
            .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/question-submissions/"+accepted.path("id").asText()).with(user("other").roles("USER")))
            .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/studio/versions/"+version).with(user("author").roles("AUTHOR")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new SaveRequest(v.path("revision").asInt(),definition()))))
            .andExpect(status().isConflict());
        JsonNode fork=body(mvc.perform(post("/api/v1/studio/versions/"+version+"/fork").with(user("author").roles("AUTHOR")).with(csrf()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(fork.path("number").asInt()).isEqualTo(2);
        assertThat(fork.path("status").asText()).isEqualTo("DRAFT");
        action(v,"archive","AUTHOR","author");
        mvc.perform(get("/api/v1/questions/"+question)).andExpect(status().isNotFound());
        String old=mvc.perform(get("/api/v1/question-submissions/"+accepted.path("id").asText()).with(user("learner").roles("USER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.question.version").value(1))
            .andExpect(jsonPath("$.data.submission.result.score").value(100)).andReturn().getResponse().getContentAsString();
        assertThat(old).doesNotContain("PRIVATE_ACCEPTED_ALIAS","acceptedAnswers","referenceSolutions");
        mvc.perform(post("/api/v1/studio/submissions/"+accepted.path("id").asText()+"/replay")
            .with(user("admin").roles("ADMIN")).with(csrf()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.reproduced").value(true));
        var actions=db.queryForList("SELECT action FROM question_audit WHERE question_id=?",String.class,question);
        assertThat(actions).contains("VALIDATION_PASSED","REQUEST_REVIEW","PUBLISH","SUBMISSION_EVALUATED","VERSION_FORKED","ARCHIVE");
    }
    @Test void enforcesRolesCsrfIndependentReviewAndStaleRevisionChecks() throws Exception {
        mvc.perform(get("/api/v1/studio/questions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/studio/questions").with(user("learner").roles("USER"))).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(post("/api/v1/studio/questions").with(user("author").roles("AUTHOR"))
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(definition()))).andExpect(status().isForbidden());
        JsonNode v=create(definition());
        String id=v.path("id").asText();
        mvc.perform(get("/api/v1/questions/"+v.path("questionId").asText())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/studio/versions/"+id).with(user("other-author").roles("AUTHOR"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/studio/versions/"+id+"/actions/request-review").with(user("author").roles("AUTHOR")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"revision\":1}")).andExpect(status().isConflict());
        v=action(v,"validate","AUTHOR","author");
        v=action(v,"request-review","AUTHOR","author");
        mvc.perform(post("/api/v1/studio/versions/"+id+"/actions/publish").with(user("author").roles("ADMIN")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new ActionRequest(v.path("revision").asInt(),"I must not approve my own question."))))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/studio/versions/"+id+"/actions/publish").with(user("reviewer").roles("REVIEWER")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"revision\":1,\"note\":\"Stale review attempt.\"}")).andExpect(status().isConflict());
    }
    @Test void communityAuthorsCannotClaimOfficialSourceOrVerifyTheirOwnWork() throws Exception {
        mvc.perform(post("/api/v1/studio/questions").param("source","OFFICIAL").with(user("member").roles("USER")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(definition()))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/studio/official-collection/import").with(user("member").roles("USER")).with(csrf())).andExpect(status().isForbidden());
        JsonNode v=body(mvc.perform(post("/api/v1/studio/questions").with(user("member").roles("USER")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(definition()))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(v.path("source").asText()).isEqualTo("COMMUNITY");
        v=action(v,"validate","USER","member");v=action(v,"request-review","USER","member");v=action(v,"publish","REVIEWER","reviewer");
        mvc.perform(post("/api/v1/studio/versions/"+v.path("id").asText()+"/actions/verify").with(user("member").roles("ADMIN")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new ActionRequest(v.path("revision").asInt(),"I reviewed my own content, which is not independent.")))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/studio/versions/"+v.path("id").asText()+"/actions/verify").with(user("reviewer").roles("REVIEWER")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new ActionRequest(v.path("revision").asInt(),"Reviewed difficulty and edge cases, but there is only one negative fixture.")))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/questions").param("source","COMMUNITY")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get("/api/v1/questions").param("source","OFFICIAL")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/v1/questions").param("verified","true")).andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
    }
    @Test void rejectsIncorrectFailureFixturesAndNeverPublishesUnsupportedEvaluators() throws Exception {
        mvc.perform(post("/api/v1/studio/ai-drafts").with(user("author").roles("AUTHOR")).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"brief\":\"Create a cache exercise\"}"))
            .andExpect(status().isServiceUnavailable());
        Definition source=definition();
        Definition broken=new Definition(source.type(),source.difficulty(),source.title(),source.statement(),source.topics(),source.languages(),source.starterCode(),source.contextCode(),
            source.prompts(),source.tests(),source.referenceSolutions(),List.of(new FailureCase("incorrect failure expectation",
                Map.of("fallback",List.of("missing"),"operator",List.of("nullish coalescing")),"","")),source.learnerExplanation(),1000,128,true);
        JsonNode invalid=action(create(broken),"validate","AUTHOR","author");
        assertThat(invalid.path("status").asText()).isEqualTo("DRAFT");
        assertThat(invalid.path("validation").path("passed").asBoolean()).isFalse();
        for (Type type:List.of(Type.TESTING,Type.ENGINEERING,Type.CODING,Type.DEBUGGING)) {
            Definition code=new Definition(type,Difficulty.EASY,"Awaiting qualified infrastructure","This must not receive a fabricated grade.",List.of("Testing"),
                List.of("python3"),Map.of("python3","print(0)"),"",List.of(),List.of(new TestCase("hidden","", "1",false)),Map.of("python3","print(1)"),
                List.of(new FailureCase("wrong",Map.of(),"print(0)","python3")),"A real evaluator must determine the result.",1000,128,false);
            JsonNode candidate=action(create(code),"validate","AUTHOR","author");
            assertThat(candidate.path("status").asText()).isEqualTo("DRAFT");
            assertThat(candidate.path("validation").path("passed").asBoolean()).isFalse();
        }
    }
}
