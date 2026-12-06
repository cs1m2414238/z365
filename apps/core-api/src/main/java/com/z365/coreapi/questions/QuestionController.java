package com.z365.coreapi.questions;

import com.z365.coreapi.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

@RestController
@RequestMapping("/api/v1")
class QuestionController {
    private final QuestionService questions;
    private final QuestionDraftAssistant assistant;
    private final OfficialQuestionCollection collection;
    private final RunnerClient runner;
    QuestionController(QuestionService questions, QuestionDraftAssistant assistant, OfficialQuestionCollection collection, RunnerClient runner) {
        this.questions=questions; this.assistant=assistant; this.collection=collection; this.runner=runner;
    }
    @GetMapping("/questions")
    ApiResponse<QuestionService.Page> list(@RequestParam(required=false) Type type,
            @RequestParam(required=false) Difficulty difficulty, @RequestParam(required=false) SourceFilter source,
            @RequestParam(defaultValue="false") boolean verified, @RequestParam(defaultValue="") String query,
            @RequestParam(defaultValue="") String topic, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(questions.published(type,difficulty,source,verified,query,topic,page,size));
    }
    @GetMapping("/questions/{id}")
    ApiResponse<PublicQuestion> detail(@PathVariable String id) { return ApiResponse.success(questions.question(id)); }
    @PostMapping("/questions/{id}/sample-runs")
    ApiResponse<QuestionService.SampleResult> runSample(@PathVariable String id,
            @Valid @RequestBody QuestionService.SampleRun input, Authentication auth) {
        QuestionService.actor(auth);
        return ApiResponse.success(questions.runSample(id, input, runner));
    }
    @PostMapping("/questions/{id}/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<Submission> submit(@PathVariable String id, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody Answer answer, Authentication auth) {
        return ApiResponse.success(questions.submit(id,answer,key,auth));
    }
    @GetMapping("/question-submissions")
    ApiResponse<List<Submission>> history(Authentication auth) { return ApiResponse.success(questions.history(auth)); }
    @GetMapping("/question-submissions/{id}")
    ApiResponse<Object> result(@PathVariable String id,Authentication auth) { return ApiResponse.success(questions.result(id,auth)); }
    @GetMapping("/studio/access")
    ApiResponse<Map<String,Boolean>> access(Authentication auth) {
        QuestionService.actor(auth);
        return ApiResponse.success(Map.of("author",true,"curator",QuestionService.role(auth,"AUTHOR") || QuestionService.review(auth),
                "reviewer",QuestionService.review(auth),"admin",QuestionService.role(auth,"ADMIN"),"aiDrafting",assistant.available()));
    }
    record DraftBrief(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=6000) String brief) {}
    @PostMapping("/studio/ai-drafts")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<Version> assist(@Valid @RequestBody DraftBrief brief,Authentication auth) {
        QuestionService.actor(auth);
        return ApiResponse.success(questions.create(assistant.draft(brief.brief()),auth));
    }
    @GetMapping("/studio/questions")
    ApiResponse<List<Version>> studio(Authentication auth) { return ApiResponse.success(questions.studio(auth)); }
    @PostMapping("/studio/questions")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<Version> create(@Valid @RequestBody Definition definition, @RequestParam(defaultValue="COMMUNITY") Source source, Authentication auth) {
        return ApiResponse.success(questions.create(definition,source,auth));
    }
    @PostMapping("/studio/official-collection/import")
    ApiResponse<OfficialQuestionCollection.ImportResult> importOfficial(Authentication auth) {
        return ApiResponse.success(collection.importDrafts(auth));
    }
    @PostMapping("/studio/coding-starter/import")
    ApiResponse<OfficialQuestionCollection.ImportResult> importCodingStarter(Authentication auth) {
        return ApiResponse.success(collection.importCodingStarter(auth));
    }
    @GetMapping("/studio/versions/{id}")
    ApiResponse<Version> version(@PathVariable String id,Authentication auth) { return ApiResponse.success(questions.getVersion(id,auth)); }
    @PatchMapping("/studio/versions/{id}")
    ApiResponse<Version> save(@PathVariable String id,@Valid @RequestBody SaveRequest input,Authentication auth) {
        return ApiResponse.success(questions.save(id,input,auth));
    }
    @PostMapping("/studio/versions/{id}/fork")
    ApiResponse<Version> fork(@PathVariable String id,Authentication auth) { return ApiResponse.success(questions.fork(id,auth)); }
    @PostMapping("/studio/versions/{id}/validate")
    ApiResponse<Version> validate(@PathVariable String id,@Valid @RequestBody ActionRequest input,Authentication auth) {
        return ApiResponse.success(questions.validate(id,input,auth));
    }
    @PostMapping("/studio/versions/{id}/actions/{action}")
    ApiResponse<Version> transition(@PathVariable String id,@PathVariable String action,
            @Valid @RequestBody ActionRequest input,Authentication auth) {
        return ApiResponse.success(questions.transition(id,action,input,auth));
    }
    @GetMapping("/studio/versions/{id}/audit")
    ApiResponse<List<Map<String,Object>>> audit(@PathVariable String id,Authentication auth) {
        return ApiResponse.success(questions.audit(id,auth));
    }
    @PostMapping("/studio/submissions/{id}/replay")
    ApiResponse<QuestionService.Replay> replay(@PathVariable String id,Authentication auth) {
        return ApiResponse.success(questions.replay(id,auth));
    }
}
