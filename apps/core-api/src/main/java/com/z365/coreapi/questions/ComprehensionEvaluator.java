package com.z365.coreapi.questions;

import org.springframework.stereotype.Component;
import java.text.Normalizer;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

@Component
class ComprehensionEvaluator implements QuestionEvaluator {
    public Type type() { return Type.COMPREHENSION; }
    public String version() { return "comprehension-exact-v1"; }
    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
    public Grade evaluate(Definition d, Answer answer, Map<String,String> execution) {
        if (!answer.answers().keySet().stream().allMatch(id -> d.prompts().stream().anyMatch(p -> p.id().equals(id))))
            throw QuestionService.bad("An answer refers to an unknown prompt.");
        int earned = 0, possible = 0;
        List<Feedback> feedback = new ArrayList<>();
        for (Prompt p : d.prompts()) {
            List<String> submitted = answer.answers().getOrDefault(p.id(), List.of());
            if (new HashSet<>(submitted).size() != submitted.size()) throw QuestionService.bad("Duplicate answers are not allowed.");
            if (p.format() == Format.SINGLE_CHOICE && submitted.size() > 1) throw QuestionService.bad("Select one answer.");
            if (p.format() == Format.SHORT_TEXT && submitted.size() > 1) throw QuestionService.bad("Enter one short answer.");
            if (p.format() != Format.SHORT_TEXT && submitted.stream().anyMatch(id -> p.choices().stream().noneMatch(c -> c.id().equals(id))))
                throw QuestionService.bad("Unknown choice.");
            boolean passed = p.format() == Format.SHORT_TEXT
                ? submitted.size() == 1 && p.acceptedAnswers().stream().map(ComprehensionEvaluator::normalize).anyMatch(normalize(submitted.getFirst())::equals)
                : new HashSet<>(submitted).equals(new HashSet<>(p.acceptedAnswers()));
            int points = passed ? p.weight() : 0;
            earned += points; possible += p.weight();
            feedback.add(new Feedback(p.id(), passed, points, p.weight()));
        }
        return new Grade(earned == possible ? "ACCEPTED" : "WRONG_ANSWER", possible == 0 ? 0 : earned * 100 / possible,
                feedback, d.learnerExplanation(), version(), Map.of());
    }
    public List<String> validate(Definition d, Map<String,String> execution) {
        List<String> errors = new ArrayList<>();
        if (d.prompts().isEmpty()) errors.add("Add at least one comprehension prompt.");
        Set<String> ids = new HashSet<>();
        for (Prompt p : d.prompts()) {
            if (!ids.add(p.id()) || p.text() == null || p.text().isBlank()) errors.add("Prompt IDs must be unique and text is required.");
            if (p.acceptedAnswers().isEmpty() || p.acceptedAnswers().stream().anyMatch(String::isBlank))
                errors.add("Every prompt needs a nonempty reference answer.");
            Set<String> choices = new HashSet<>();
            for (Choice c : p.choices()) if (!choices.add(c.id()) || c.text().isBlank()) errors.add("Choice IDs must be unique and choice text is required.");
            if (new HashSet<>(p.acceptedAnswers()).size() != p.acceptedAnswers().size()) errors.add("Reference answers must be unique.");
            if (p.format() != Format.SHORT_TEXT) {
                if (choices.size() < 2 || !choices.containsAll(p.acceptedAnswers())) errors.add("Choice references must match two or more available choices.");
                if (p.format() == Format.SINGLE_CHOICE && p.acceptedAnswers().size() != 1) errors.add("Single-choice prompts need one reference choice.");
            }
            if (p.format() == Format.SHORT_TEXT && !p.choices().isEmpty()) errors.add("Short-text prompts cannot have choices.");
        }
        if (!errors.isEmpty()) return errors;
        Map<String,List<String>> reference = new LinkedHashMap<>();
        d.prompts().forEach(p -> reference.put(p.id(), p.format() == Format.SHORT_TEXT ? List.of(p.acceptedAnswers().getFirst()) : p.acceptedAnswers()));
        if (!evaluate(d, new Answer("validation", reference, "", ""), execution).verdict().equals("ACCEPTED"))
            errors.add("Reference answers failed evaluation.");
        if (d.failureCases().isEmpty()) errors.add("Add at least one intended wrong-answer fixture.");
        for (FailureCase f : d.failureCases()) {
            try {
                if (f.answers().isEmpty() || !evaluate(d, new Answer("validation", f.answers(), "", ""), execution).verdict().equals(f.expectedVerdict()))
                    errors.add("Intended failure did not produce " + f.expectedVerdict() + ": " + f.name());
            } catch (RuntimeException invalid) { errors.add("Invalid failure fixture: " + f.name()); }
        }
        return errors;
    }
}
