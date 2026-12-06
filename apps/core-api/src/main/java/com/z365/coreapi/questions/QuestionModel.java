package com.z365.coreapi.questions;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;

/** Private authoring contract. Never serialize Definition directly to learners. */
public final class QuestionModel {
    private QuestionModel() {}
    public enum Type { CODING, COMPREHENSION, DEBUGGING, TESTING, ENGINEERING }
    public enum Status { DRAFT, VALIDATING, VALIDATED, IN_REVIEW, PUBLISHED, ARCHIVED }
    public enum Difficulty { EASY, MEDIUM, HARD }
    public enum Format { SINGLE_CHOICE, MULTI_CHOICE, SHORT_TEXT }
    public enum Source { OFFICIAL, COMMUNITY }
    public enum SourceFilter { OFFICIAL, COMMUNITY, AI_ASSISTED }

    public record Choice(@NotBlank @Size(max=50) String id, @NotNull @Size(max=2000) String text) {}
    public record Prompt(
        @NotBlank @Size(max=50) String id, @Size(max=6000) String text, @NotNull Format format,
        @NotNull @Size(max=12) List<@Valid Choice> choices,
        @NotNull @Size(max=12) List<@Size(max=2000) String> acceptedAnswers,
        @Min(1) @Max(100) int weight) {}
    public record TestCase(
        @NotBlank @Size(max=50) String id, @Size(max=8000) String input,
        @Size(max=8000) String expectedOutput, boolean visible) {}
    public record FailureCase(
        @NotBlank @Size(max=100) String name,
        @NotNull @Size(max=20) Map<@Size(max=50) String, @Size(max=12) List<@Size(max=2000) String>> answers,
        @Size(max=24000) String source, @Size(max=30) String language,
        @Pattern(regexp="WRONG_ANSWER|RUNTIME_ERROR|TIME_LIMIT|MEMORY_LIMIT|OUTPUT_LIMIT|COMPILE_ERROR") String expectedVerdict) {
        public FailureCase { if (expectedVerdict == null) expectedVerdict = "WRONG_ANSWER"; }
        public FailureCase(String name,Map<String,List<String>> answers,String source,String language) {
            this(name,answers,source,language,"WRONG_ANSWER");
        }
    }
    public record Definition(
        @NotNull Type type, @NotNull Difficulty difficulty,
        @NotBlank @Size(max=150) String title, @NotNull @Size(max=24000) String statement,
        @NotNull @Size(max=12) List<@Size(max=50) String> topics,
        @NotNull @Size(max=4) List<@Size(max=30) String> languages,
        @NotNull @Size(max=4) Map<@Size(max=30) String, @Size(max=24000) String> starterCode,
        @NotNull @Size(max=20000) String contextCode,
        @NotNull @Size(max=20) List<@Valid Prompt> prompts,
        @NotNull @Size(max=20) List<@Valid TestCase> tests,
        @NotNull @Size(max=4) Map<@Size(max=30) String, @Size(max=24000) String> referenceSolutions,
        @NotNull @Size(max=5) List<@Valid FailureCase> failureCases,
        @NotNull @Size(max=6000) String learnerExplanation,
        @Min(250) @Max(5000) int timeLimitMs, @Min(64) @Max(256) int memoryLimitMb,
        boolean aiAssisted) {}
    public record SaveRequest(@Min(1) int revision, @NotNull @Valid Definition definition) {}
    public record ActionRequest(@Min(1) int revision, @Size(max=2000) String note) {}
    public record Answer(
        @NotBlank @Size(max=36) String versionId,
        @NotNull @Size(max=20) Map<@Size(max=50) String, @Size(max=12) List<@Size(max=2000) String>> answers,
        @Size(max=24000) String source, @Size(max=30) String language) {}
    public record PublicPrompt(String id, String text, Format format, List<Choice> choices, int weight) {}
    public record PublicTest(String id, String input, String expectedOutput) {}
    public record PublicQuestion(
        String id, String versionId, int version, String contentHash, Type type, Difficulty difficulty,
        String title, String statement, List<String> topics, List<String> languages,
        Map<String,String> starterCode, String contextCode, List<PublicPrompt> prompts,
        List<PublicTest> examples, int timeLimitMs, int memoryLimitMb,
        Source source, String authorName, boolean verified, boolean aiAssisted) {}
    public record Feedback(String id, boolean passed, int earned, int possible) {}
    public record Grade(String verdict, int score, List<Feedback> feedback, String explanation,
                        String evaluatorVersion, Map<String,String> execution) {}
    public record ValidationReport(boolean passed, List<String> checks, String contentHash,
                                   String evaluatorVersion, Map<String,String> execution) {}
    public record Version(String id, String questionId, int number, int revision, String authorId,
                          Status status, String contentHash, Definition definition,
                          ValidationReport validation, String validatedHash, String reviewerId, String reviewNote,
                          Source source, String authorName, boolean verified) {}
    public record Submission(String id, String versionId, String state, String contentHash,
                             String evaluatorVersion, Grade result, String createdAt) {}
}
