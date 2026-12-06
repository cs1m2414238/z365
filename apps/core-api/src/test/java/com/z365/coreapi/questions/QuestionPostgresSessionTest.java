package com.z365.coreapi.questions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"z365.integrations.sync-enabled=false","server.servlet.session.cookie.name=Z365_QA_SESSION"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PROFILE_TEST_DB_URL",matches=".+")
class QuestionPostgresSessionTest {
    static final String PASSWORD="temporary-question-test-passphrase";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",()->System.getenv("PROFILE_TEST_DB_URL"));
        r.add("spring.datasource.username",()->System.getenv("PROFILE_TEST_DB_USER"));
        r.add("spring.datasource.password",()->System.getenv("PROFILE_TEST_DB_PASSWORD"));
    }
    record Session(MockHttpSession session,String header,String token){}
    Session csrf(MockHttpSession session)throws Exception{
        var request=get("/api/v1/auth/csrf");if(session!=null)request.session(session);
        MvcResult result=mvc.perform(request).andExpect(status().isOk()).andReturn();
        var data=json.readTree(result.getResponse().getContentAsString()).path("data");
        return new Session((MockHttpSession)result.getRequest().getSession(false),data.path("headerName").asText(),data.path("token").asText());
    }
    JsonNode write(MockHttpServletRequestBuilder request,Session s,Object data,int status)throws Exception{
        return json.readTree(mvc.perform(request.session(s.session()).header(s.header(),s.token()).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(data))).andExpect(status().is(status)).andReturn().getResponse().getContentAsString()).path("data");
    }
    Session account(String username,String role)throws Exception{
        JsonNode user=write(post("/api/v1/auth/register"),csrf(null),Map.of("username",username,"email",username+"@question-test.invalid",
            "displayName","Question Studio test "+role,"password",PASSWORD),201);
        if(!role.equals("USER")) db.update("UPDATE users SET role=? WHERE id=?","ROLE_"+role,user.path("id").asText());
        return signIn(username);
    }
    Session signIn(String username) throws Exception {
        Session anonymous=csrf(null);
        MvcResult login=mvc.perform(post("/api/v1/auth/login").session(anonymous.session()).header(anonymous.header(),anonymous.token())
            .param("username",username).param("password",PASSWORD)).andExpect(status().isNoContent()).andReturn();
        return csrf((MockHttpSession)login.getRequest().getSession(false));
    }

    @Test void savesManualProfileLinksAndRollsBackRegistrationForInvalidLinks() throws Exception {
        String username = "links_" + UUID.randomUUID().toString().substring(0, 8);
        var request = new HashMap<String, Object>(Map.of("username", username,
                "email", username + "@question-test.invalid", "displayName", "Manual links test", "password", PASSWORD));
        var badge = "https://www.credly.com/badges/01234567-0123-0123-0123-0123456789ab/public_url";
        var leetcode = Map.of("platform", "leetcode", "handle", "https://leetcode.com/u/Example/");
        request.put("platformLinks", List.of(leetcode, Map.of("platform", "aws", "handle", "https://example.org/badge")));
        write(post("/api/v1/auth/register"), csrf(null), request, 400);

        request.put("platformLinks", List.of(leetcode, Map.of("platform", "aws", "handle", badge)));
        var profile = write(post("/api/v1/auth/register"), csrf(null), request, 201);
        assertThat(db.queryForList("SELECT handle FROM platform_accounts WHERE user_id=? ORDER BY platform",
                String.class, profile.path("id").asText())).containsExactly(badge, "example");

        Session owner = signIn(username);
        String connectionId = db.queryForObject("SELECT id FROM platform_accounts WHERE user_id=? AND platform='leetcode'",
                String.class, profile.path("id").asText());
        String ratingPath = "/api/v1/users/me/platforms/leetcode/" + connectionId + "/rating";
        write(patch(ratingPath), owner, Map.of("rating", -1), 400);
        String other = "other_" + UUID.randomUUID().toString().substring(0, 8);
        write(patch(ratingPath), account(other, "USER"), Map.of("rating", 1700), 404);
        var saved = write(patch(ratingPath), owner, Map.of("rating", 1700), 200);
        assertThat(saved.path("selfReportedRating").asInt()).isEqualTo(1700);
        assertThat(saved.path("rating").isNull()).isTrue();
        mvc.perform(get("/api/v1/users/" + username + "/platforms").session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[1].selfReportedRating").value(1700));
        write(patch(ratingPath), owner, Collections.singletonMap("rating", null), 200);
        mvc.perform(get("/api/v1/users/" + username + "/platforms").session(owner.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[1].selfReportedRating").doesNotExist());
    }

    @Test void authenticatesSeparateAuthorReviewerAndLearnerAgainstFlywayPostgres()throws Exception{
        String suffix=UUID.randomUUID().toString().substring(0,8);
        String authorName="qs_author_"+suffix,reviewerName="qs_review_"+suffix,learnerName="qs_learner_"+suffix;
        Session author=account(authorName,"AUTHOR"),reviewer=account(reviewerName,"REVIEWER"),learner=account(learnerName,"USER");
        mvc.perform(get("/api/v1/studio/access").session(author.session())).andExpect(status().isOk()).andExpect(jsonPath("$.data.author").value(true));
        mvc.perform(get("/api/v1/studio/questions").session(learner.session())).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        var base=QuestionWorkflowTest.definition();
        var unique=new QuestionModel.Definition(base.type(),base.difficulty(),base.title(),base.statement()+" Test fixture "+suffix,base.topics(),base.languages(),base.starterCode(),base.contextCode(),base.prompts(),base.tests(),base.referenceSolutions(),base.failureCases(),base.learnerExplanation(),base.timeLimitMs(),base.memoryLimitMb(),base.aiAssisted());
        JsonNode v=write(post("/api/v1/studio/questions"),author,unique,201);
        String version=v.path("id").asText(),question=v.path("questionId").asText();
        v=write(post("/api/v1/studio/versions/"+version+"/validate"),author,Map.of("revision",v.path("revision").asInt()),200);
        assertThat(v.path("status").asText()).isEqualTo("VALIDATED");
        v=write(post("/api/v1/studio/versions/"+version+"/actions/request-review"),author,Map.of("revision",v.path("revision").asInt()),200);
        v=write(post("/api/v1/studio/versions/"+version+"/actions/publish"),reviewer,Map.of("revision",v.path("revision").asInt(),"note","Reviewed reference answers and failure fixtures independently."),200);
        assertThat(v.path("status").asText()).isEqualTo("PUBLISHED");
        var answer=new QuestionModel.Answer(version,Map.of("fallback",List.of("missing"),"operator",List.of("nullish coalescing")),"","");
        var result=write(post("/api/v1/questions/"+question+"/submissions").header("Idempotency-Key","native-"+suffix),learner,answer,201);
        assertThat(result.path("result").path("score").asInt()).isEqualTo(100);
        String raw=mvc.perform(get("/api/v1/questions/"+question)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(raw).doesNotContain("acceptedAnswers","PRIVATE_ACCEPTED_ALIAS","referenceSolutions");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='6' AND success=TRUE",Long.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='7' AND success=TRUE",Long.class)).isEqualTo(1);
        var imported=write(post("/api/v1/studio/official-collection/import"),author,Map.of(),200);
        assertThat(imported.path("imported").asInt()+ (imported.path("alreadyImported").asBoolean()?40:0)).isEqualTo(40);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM studio_questions WHERE source='OFFICIAL'",Long.class)).isEqualTo(40);
        if(!imported.path("alreadyImported").asBoolean()) {
        assertThat(db.queryForObject("SELECT COUNT(*) FROM studio_questions q JOIN question_versions v ON v.question_id=q.id WHERE q.source='OFFICIAL' AND v.status='PUBLISHED'",Long.class)).isZero();
        String officialId=db.queryForObject("SELECT v.id FROM question_versions v JOIN studio_questions q ON q.id=v.question_id WHERE q.source='OFFICIAL' ORDER BY v.title LIMIT 1",String.class);
        var official=json.readTree(mvc.perform(get("/api/v1/studio/versions/"+officialId).session(reviewer.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
        official=write(post("/api/v1/studio/versions/"+officialId+"/actions/publish"),reviewer,Map.of("revision",official.path("revision").asInt(),"note","Reviewed concrete code reasoning, answer variants, difficulty and edge cases."),200);
        official=write(post("/api/v1/studio/versions/"+officialId+"/actions/verify"),reviewer,Map.of("revision",official.path("revision").asInt(),"note","Independently checked difficulty, both negative fixtures and coverage of the boundary behavior."),200);
        assertThat(official.path("verified").asBoolean()).isTrue();
        }
        mvc.perform(get("/api/v1/questions").param("source","OFFICIAL").param("verified","true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1)).andExpect(jsonPath("$.data.items[0].aiAssisted").value(true));
        String codingImport = "/api/v1/studio/coding-starter/import";
        write(post(codingImport), learner, Map.of(), 403);
        var coding = write(post(codingImport), author, Map.of(), 200);
        assertThat(coding.path("imported").asInt()).isEqualTo(3);
        assertThat(write(post(codingImport), author, Map.of(), 200).path("alreadyImported").asBoolean()).isTrue();
        mvc.perform(get("/api/v1/questions").param("type", "CODING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        String output=System.getenv("QUESTION_QA_OUTPUT");
        if(output!=null&&!output.isBlank()) Files.writeString(Path.of(output),json.writeValueAsString(Map.of("author",authorName,"reviewer",reviewerName,"learner",learnerName,"questionId",question,"versionId",version,"submissionId",result.path("id").asText(),"testOnly",true)));
        mvc.perform(post("/api/v1/auth/logout").session(learner.session()).header(learner.header(),learner.token()))
            .andExpect(status().isNoContent()).andExpect(cookie().maxAge("Z365_QA_SESSION",0));
    }
}
