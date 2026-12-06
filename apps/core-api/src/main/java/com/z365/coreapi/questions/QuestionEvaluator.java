package com.z365.coreapi.questions;

import java.util.List;
import static com.z365.coreapi.questions.QuestionModel.*;

interface QuestionEvaluator {
    Type type();
    String version();
    Grade evaluate(Definition definition, Answer answer, java.util.Map<String,String> execution);
    List<String> validate(Definition definition, java.util.Map<String,String> execution);
    default java.util.Map<String,String> validationContext(Definition definition) { return java.util.Map.of(); }
}
