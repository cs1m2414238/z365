package com.z365.coreapi.questions;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;
import jakarta.validation.Validation;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;
import static org.assertj.core.api.Assertions.assertThat;

class OfficialQuestionCollectionTest {
    @Test void starterCodingDraftsMeetTheCollectionContract() throws Exception {
        try (var input = new ClassPathResource("questions/coding-starter-v1.json").getInputStream();
             var factory = Validation.buildDefaultValidatorFactory()) {
            var drafts = JsonMapper.builder().build().readValue(input, Definition[].class);
            assertThat(drafts).hasSize(3);
            for (Definition draft : drafts) {
                assertThat(factory.getValidator().validate(draft)).as(draft.title()).isEmpty();
                assertThat(draft.type()).isEqualTo(Type.CODING);
                assertThat(draft.languages()).containsExactly("python3");
                assertThat(draft.tests().stream().filter(TestCase::visible)).hasSize(2);
                assertThat(draft.tests().stream().filter(test -> !test.visible())).hasSize(2);
                assertThat(draft.failureCases()).hasSize(2);
            }
        }
    }
    @Test void allFortyDraftsHaveValidKeysAndRejectTwoDistinctMistakes() throws Exception {
        var json=JsonMapper.builder().build();
        try(var input=new ClassPathResource("questions/comprehension-foundations-v1.json").getInputStream();
            var factory=Validation.buildDefaultValidatorFactory()) {
            Definition[] definitions=json.readValue(input,Definition[].class);
            assertThat(definitions).hasSize(40);
            Set<String> fingerprints=new HashSet<>();
            var evaluator=new ComprehensionEvaluator();
            for(Definition d:definitions) {
                assertThat(factory.getValidator().validate(d)).as(d.title()).isEmpty();
                assertThat(d.aiAssisted()).isTrue();
                assertThat(fingerprints.add(QuestionService.duplicateKey(d))).as(d.title()).isTrue();
                assertThat(evaluator.validate(d,Map.of())).as(d.title()).isEmpty();
                assertThat(d.failureCases()).hasSizeGreaterThanOrEqualTo(2);
                assertThat(d.learnerExplanation().length()).isGreaterThanOrEqualTo(80);
            }
        }
    }
}
