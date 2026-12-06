package com.z365.coreapi.questions;

import org.springframework.stereotype.Component;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

abstract class CodeEvaluator implements QuestionEvaluator {
    private final RunnerClient runner;
    CodeEvaluator(RunnerClient runner) { this.runner = runner; }
    public String version() { return type().name().toLowerCase(Locale.ROOT) + "-stdout-v1"; }
    public Map<String,String> validationContext(Definition d) { return runner.plan(d); }
    private static String output(String s) { return s.replace("\r\n", "\n").stripTrailing(); }
    public Grade evaluate(Definition d, Answer answer, Map<String,String> execution) {
        if (answer.source() == null || answer.source().isBlank() || !d.languages().contains(answer.language()))
            throw QuestionService.bad("Choose an allowed language and provide source code.");
        int passed = 0; String verdict = "ACCEPTED";
        List<Feedback> visible = new ArrayList<>();
        for (TestCase test : d.tests()) {
            var result = runner.run(d, answer.source(), answer.language(), test.input(), execution);
            String testVerdict = !"OK".equals(result.verdict()) ? result.verdict()
                : output(result.stdout()).equals(output(test.expectedOutput())) ? "ACCEPTED" : "WRONG_ANSWER";
            boolean ok = "ACCEPTED".equals(testVerdict);
            if (ok) passed++;
            if (!ok && "ACCEPTED".equals(verdict)) verdict = testVerdict;
            if (test.visible()) visible.add(new Feedback(test.id(), ok, ok ? 1 : 0, 1));
        }
        return new Grade(verdict, d.tests().isEmpty() ? 0 : passed * 100 / d.tests().size(), visible,
                d.learnerExplanation(), version(), execution);
    }
    public List<String> validate(Definition d, Map<String,String> execution) {
        List<String> errors = new ArrayList<>();
        if (d.tests().isEmpty() || d.tests().size() > 10 || d.tests().stream().noneMatch(t -> !t.visible()))
            errors.add("Code questions require 1–10 tests, including at least one hidden test.");
        if (d.languages().isEmpty() || d.languages().size() > 3 || !d.referenceSolutions().keySet().containsAll(d.languages()))
            errors.add("Every allowed language needs a reference solution.");
        if (new HashSet<>(d.tests().stream().map(TestCase::id).toList()).size() != d.tests().size())
            errors.add("Test IDs must be unique.");
        long runs = (long)d.tests().size() * (d.languages().size() + d.failureCases().size() + (type()==Type.DEBUGGING ? d.languages().size() : 0));
        if (runs * d.timeLimitMs() > 60_000) errors.add("Validation exceeds its 60-second execution budget. Reduce tests, languages, or time limits.");
        if (!errors.isEmpty()) return errors;
        for (String language : d.languages()) {
            Grade grade = evaluate(d, new Answer("validation", Map.of(), d.referenceSolutions().get(language), language), execution);
            if (!grade.verdict().equals("ACCEPTED")) errors.add("Reference solution failed for " + language + ".");
            if (type() == Type.DEBUGGING) {
                String broken = d.starterCode().get(language);
                if (broken == null || broken.isBlank()) errors.add("Debugging requires a buggy starter for " + language + ".");
                else if (evaluate(d, new Answer("validation", Map.of(), broken, language), execution).verdict().equals("ACCEPTED"))
                    errors.add("The debugging starter unexpectedly passes all tests.");
            }
        }
        if (d.failureCases().isEmpty()) errors.add("Add an intended failing program.");
        for (FailureCase f : d.failureCases()) {
            if (f.source() == null || f.source().isBlank() || !d.languages().contains(f.language())) errors.add("Invalid failing program: " + f.name());
            else if (!evaluate(d, new Answer("validation", Map.of(), f.source(), f.language()), execution).verdict().equals(f.expectedVerdict()))
                errors.add("Intended failing program did not produce " + f.expectedVerdict() + ": " + f.name());
        }
        return errors;
    }
}
@Component
class CodingEvaluator extends CodeEvaluator {
    CodingEvaluator(RunnerClient runner) { super(runner); }
    public Type type() { return Type.CODING; }
}
@Component
class DebuggingEvaluator extends CodeEvaluator {
    DebuggingEvaluator(RunnerClient runner) { super(runner); }
    public Type type() { return Type.DEBUGGING; }
}
@Component
class TestingEvaluator implements QuestionEvaluator {
    public Type type() { return Type.TESTING; }
    public String version() { return "testing-unqualified-v1"; }
    public Grade evaluate(Definition d, Answer a, Map<String,String> context) { throw RunnerClient.unavailable(); }
    public List<String> validate(Definition d, Map<String,String> context) { return List.of("TESTING publication is blocked until mutation-suite qualification is implemented."); }
}
@Component
class EngineeringEvaluator implements QuestionEvaluator {
    public Type type() { return Type.ENGINEERING; }
    public String version() { return "engineering-unqualified-v1"; }
    public Grade evaluate(Definition d, Answer a, Map<String,String> context) { throw RunnerClient.unavailable(); }
    public List<String> validate(Definition d, Map<String,String> context) { return List.of("ENGINEERING publication is blocked until its reproducible assessment contract is qualified."); }
}
