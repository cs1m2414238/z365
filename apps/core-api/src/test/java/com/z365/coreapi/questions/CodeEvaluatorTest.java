package com.z365.coreapi.questions;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CodeEvaluatorTest {
    @Test void sampleRunsOnlyUsePublishedPublicExamples() {
        QuestionStore store = mock(QuestionStore.class);
        RunnerClient runner = mock(RunnerClient.class);
        Definition definition = coding(Type.CODING);
        Map<String, String> execution = Map.of("runtime", "runsc");
        var validation = new ValidationReport(true, List.of(), "hash", "coding-stdout-v1", execution);
        when(store.current("question")).thenReturn("version");
        when(store.version("version", false)).thenReturn(new Version("version", "question", 1, 1,
                "author", Status.PUBLISHED, "hash", definition, validation, "hash", null, null,
                Source.OFFICIAL, "author", false));
        var service = new QuestionService(store, List.of(new CodingEvaluator(runner)));
        assertThatThrownBy(() -> service.runSample("question",
                new QuestionService.SampleRun("version", "hidden-secret-case", "python3", "candidate"), runner))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        verifyNoInteractions(runner);
        when(runner.run(definition, "candidate", "python3", "2", execution))
                .thenReturn(new RunnerClient.RunResult("OK", "4\n", "image", "1"));
        assertThat(service.runSample("question",
                new QuestionService.SampleRun("version", "visible", "python3", "candidate"), runner))
                .isEqualTo(new QuestionService.SampleResult("OK", "4\n"));
    }

    static Definition coding(Type type) {
        return new Definition(type,Difficulty.EASY,"Double a number","Read a number and double it.",List.of("Arithmetic"),
            List.of("python3"),Map.of("python3","print(0)"),"",List.of(),
            List.of(new TestCase("visible","2","4",true),new TestCase("hidden-secret-case","7","14-PRIVATE-EXPECTED",false)),
            Map.of("python3","reference-private"),List.of(new FailureCase("wrong program",Map.of(),"broken-private","python3")),
            "Compute from the input, rather than printing a constant.",1000,128,false);
    }
    @Test void usesTheIsolatedRunnerAndNeverReturnsHiddenInputOutputOrSource() {
        RunnerClient runner=mock(RunnerClient.class);
        Map<String,String> pin=Map.of("image:python3","sha256:"+"a".repeat(64),"protocol","1","runtime","runsc");
        Definition d=coding(Type.CODING);
        when(runner.run(eq(d),eq("candidate"),eq("python3"),eq("2"),eq(pin)))
            .thenReturn(new RunnerClient.RunResult("OK","4\n",pin.get("image:python3"),"1"));
        when(runner.run(eq(d),eq("candidate"),eq("python3"),eq("7"),eq(pin)))
            .thenReturn(new RunnerClient.RunResult("OK","wrong-private-output",pin.get("image:python3"),"1"));
        Grade grade=new CodingEvaluator(runner).evaluate(d,new Answer("v1",Map.of(),"candidate","python3"),pin);
        assertThat(grade.verdict()).isEqualTo("WRONG_ANSWER");
        assertThat(grade.score()).isEqualTo(50);
        assertThat(grade.feedback()).hasSize(1);
        String result=JsonMapper.builder().build().writeValueAsString(grade);
        assertThat(result).doesNotContain("PRIVATE-EXPECTED","hidden-secret-case","wrong-private-output","reference-private","broken-private");
        verify(runner,times(2)).run(eq(d),eq("candidate"),eq("python3"),anyString(),eq(pin));
    }
    @Test void debuggingRejectsABuggyStarterThatAlreadyPassesAllTests() {
        RunnerClient runner=mock(RunnerClient.class);
        Definition d=coding(Type.DEBUGGING);
        when(runner.run(eq(d),anyString(),eq("python3"),eq("2"),anyMap()))
            .thenReturn(new RunnerClient.RunResult("OK","4","digest","1"));
        when(runner.run(eq(d),anyString(),eq("python3"),eq("7"),anyMap()))
            .thenReturn(new RunnerClient.RunResult("OK","14-PRIVATE-EXPECTED","digest","1"));
        var errors=new DebuggingEvaluator(runner).validate(d,Map.of());
        assertThat(errors).contains("The debugging starter unexpectedly passes all tests.","Intended failing program did not produce WRONG_ANSWER: wrong program");
    }
    @Test void infrastructureFailureNeverBecomesAWrongAnswerOrAnAcceptedGrade() {
        RunnerClient runner=mock(RunnerClient.class);
        when(runner.run(any(),anyString(),anyString(),anyString(),anyMap())).thenThrow(RunnerClient.unavailable());
        assertThatThrownBy(()->new CodingEvaluator(runner).evaluate(coding(Type.CODING),new Answer("v",Map.of(),"candidate","python3"),Map.of()))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }
}
