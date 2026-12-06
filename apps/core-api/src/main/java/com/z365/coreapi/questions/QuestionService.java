package com.z365.coreapi.questions;

import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

@Service
class QuestionService {
    private final QuestionStore store;
    private final Map<Type,QuestionEvaluator> evaluators;
    QuestionService(QuestionStore store, List<QuestionEvaluator> strategies) {
        this.store = store;
        this.evaluators = new EnumMap<>(Type.class);
        strategies.forEach(strategy -> evaluators.put(strategy.type(), strategy));
    }
    static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Question or submission not found."); }
    static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "This version changed or its state does not allow that action. Reload it."); }
    static String actor(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue.");
        return auth.getName();
    }
    static boolean role(Authentication auth, String role) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }
    static boolean review(Authentication auth) { return role(auth,"REVIEWER") || role(auth,"ADMIN"); }
    static void staff(Authentication auth) {
        actor(auth);
        if (!role(auth,"AUTHOR") && !review(auth)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Question Studio requires an author, reviewer, or admin role.");
    }
    private void owner(Version v, Authentication auth) {
        actor(auth);
        if (!v.authorId().equals(actor(auth))) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the question's author can edit it.");
    }
    private void read(Version v, Authentication auth) {
        actor(auth);
        if (!review(auth) && !v.authorId().equals(actor(auth))) throw missing();
    }
    private void expected(Version v, int revision, Status status) {
        if (v.revision() != revision || v.status() != status) throw conflict();
    }
    static String hash(String source) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
    private String topics(Definition d) { return "|" + String.join("|", d.topics()).toLowerCase(Locale.ROOT) + "|"; }
    static String duplicateKey(Definition d) {
        // Preserve case and indentation in code: both can change program meaning.
        return hash(d.type()+"\n"+d.statement().strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT)+"\n"+
            d.contextCode().replace("\r\n","\n").strip()+"\n"+
            String.join("\n",d.prompts().stream().map(p->p.text().strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT)).toList()));
    }
    private void insertVersion(String id, String question, int number, Definition d) {
        store.database().update("""
            INSERT INTO question_versions (id,question_id,version_number,type,status,definition,content_hash,title,difficulty,topics_text,ai_assisted,duplicate_key)
            VALUES (?,?,?,?,'DRAFT',?,?,?,?,?,?,?)
            """, id, question, number, d.type().name(), store.encode(d), hash(store.encode(d)), d.title(), d.difficulty().name(), topics(d),d.aiAssisted(),duplicateKey(d));
    }
    Version create(Definition definition, Authentication auth) {
        return create(definition,Source.COMMUNITY,auth);
    }
    Version create(Definition definition, Source source, Authentication auth) {
        actor(auth);
        if(source==Source.OFFICIAL) staff(auth);
        return store.tx(() -> {
            Long drafts=store.database().queryForObject("SELECT COUNT(*) FROM studio_questions WHERE author_id=?",Long.class,actor(auth));
            if(drafts>=200) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Question authoring limit reached. Contact a platform admin.");
            String question = UUID.randomUUID().toString(), version = UUID.randomUUID().toString();
            String name=store.database().queryForList("SELECT username FROM users WHERE id=?",String.class,actor(auth)).stream().findFirst().orElse("Z365 contributor");
            store.database().update("INSERT INTO studio_questions (id,author_id,source,author_name) VALUES (?,?,?,?)", question, actor(auth),source.name(),name);
            insertVersion(version, question, 1, definition);
            store.audit(actor(auth), "DRAFT_CREATED", question, version, null, source+"; "+(definition.aiAssisted() ? "AI-assisted draft; validation and independent review required." : "Contributor-authored draft."));
            return store.version(version, false);
        });
    }
    List<Version> studio(Authentication auth) {
        actor(auth);
        String sql = "SELECT v.id FROM question_versions v JOIN studio_questions q ON q.id=v.question_id";
        List<String> ids = review(auth)
            ? store.database().queryForList(sql + " ORDER BY v.created_at DESC LIMIT 200", String.class)
            : store.database().queryForList(sql + " WHERE q.author_id=? ORDER BY v.created_at DESC LIMIT 200", String.class, actor(auth));
        return ids.stream().map(id -> store.version(id,false)).toList();
    }
    Version getVersion(String id, Authentication auth) {
        Version v = store.version(id,false); read(v,auth); return v;
    }
    Version save(String id, SaveRequest input, Authentication auth) {
        return store.tx(() -> {
            Version v = store.version(id,true); owner(v,auth); expected(v,input.revision(),Status.DRAFT);
            Definition d = input.definition();
            if (d.type() != v.definition().type()) throw bad("Create a new question to change its question type.");
            if(v.definition().aiAssisted() && !d.aiAssisted()) throw bad("AI-assisted provenance cannot be removed.");
            store.database().update("""
                UPDATE question_versions SET definition=?,content_hash=?,title=?,difficulty=?,topics_text=?,ai_assisted=?,duplicate_key=?,verified=FALSE,
                revision=revision+1,validation_report=NULL,validated_hash=NULL,reviewer_id=NULL,review_note=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=?
                """, store.encode(d),hash(store.encode(d)),d.title(),d.difficulty().name(),topics(d),d.aiAssisted(),duplicateKey(d),id);
            store.audit(actor(auth),"DRAFT_SAVED",v.questionId(),id,null,"Revision " + (v.revision()+1));
            return store.version(id,false);
        });
    }
    Version fork(String id, Authentication auth) {
        return store.tx(() -> {
            Version base = store.version(id,true); owner(base,auth);
            store.database().queryForObject("SELECT id FROM studio_questions WHERE id=? FOR UPDATE", String.class, base.questionId());
            Integer next = store.database().queryForObject("SELECT MAX(version_number)+1 FROM question_versions WHERE question_id=?",Integer.class,base.questionId());
            String version = UUID.randomUUID().toString();
            insertVersion(version,base.questionId(),next,base.definition());
            store.audit(actor(auth),"VERSION_FORKED",base.questionId(),version,null,"Forked immutable version " + base.number());
            return store.version(version,false);
        });
    }
    Version validate(String id, ActionRequest input, Authentication auth) {
        Version v = store.tx(() -> {
            Version current = store.version(id,true); owner(current,auth); expected(current,input.revision(),Status.DRAFT);
            store.database().update("UPDATE question_versions SET status='VALIDATING',revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
            store.audit(actor(auth),"VALIDATION_STARTED",current.questionId(),id,null,"Content " + current.contentHash());
            return store.version(id,false);
        });
        QuestionEvaluator evaluator = evaluators.get(v.definition().type());
        ValidationReport report;
        try {
            List<String> errors = commonValidation(v.definition());
            Long duplicates=store.database().queryForObject("SELECT COUNT(*) FROM question_versions WHERE question_id<>? AND duplicate_key=? AND status<>'ARCHIVED'",Long.class,v.questionId(),duplicateKey(v.definition()));
            if(duplicates>0) errors.add("Equivalent question content already exists. Revise the learning objective or contribute to the existing question.");
            Map<String,String> execution = errors.isEmpty() ? evaluator.validationContext(v.definition()) : Map.of();
            if (errors.isEmpty()) errors.addAll(evaluator.validate(v.definition(),execution));
            report = new ValidationReport(errors.isEmpty(), errors.isEmpty() ? List.of("Reference answers passed all checks.", "Intended failure cases matched their expected verdicts.",
                    "Exact duplicate check passed.","Coverage: "+v.definition().prompts().size()+" prompts, "+v.definition().tests().size()+" execution cases ("+v.definition().tests().stream().filter(t->!t.visible()).count()+" hidden), "+v.definition().failureCases().size()+" intended failures.",
                    "Difficulty "+v.definition().difficulty()+" and conceptual edge-case coverage require reviewer judgment; the bot does not certify them.") : errors,
                    v.contentHash(),evaluator.version(),execution);
        } catch (Exception unavailable) {
            report = new ValidationReport(false,List.of("Validation could not complete. Check the isolated execution service and try again."),
                v.contentHash(),evaluator.version(),Map.of());
        }
        ValidationReport finalReport = report;
        return store.tx(() -> {
            Version current = store.version(id,true); expected(current,v.revision(),Status.VALIDATING);
            store.database().update("""
                UPDATE question_versions SET status=?,validation_report=?,validated_hash=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?
                """, finalReport.passed() ? "VALIDATED" : "DRAFT",store.encode(finalReport),
                finalReport.passed() ? v.contentHash() : null,id);
            store.audit(actor(auth),finalReport.passed() ? "VALIDATION_PASSED" : "VALIDATION_FAILED",v.questionId(),id,null,"Content " + v.contentHash());
            return store.version(id,false);
        });
    }
    private List<String> commonValidation(Definition d) {
        List<String> errors = new ArrayList<>();
        if (d.statement().isBlank()) errors.add("A learner-facing statement is required.");
        if (d.learnerExplanation().isBlank()) errors.add("Add a learner-facing explanation without hidden solutions.");
        if (d.topics().isEmpty() || d.topics().stream().anyMatch(t -> !t.matches("[a-zA-Z0-9 .+#-]{1,50}")))
            errors.add("Add topics using letters, numbers, spaces, dots, +, #, or -.");
        if (new HashSet<>(d.languages()).size() != d.languages().size()) errors.add("Languages must be unique.");
        if (d.languages().stream().anyMatch(l -> !Set.of("python3","javascript","java21").contains(l)))
            errors.add("Unknown execution language.");
        return errors;
    }
    Version transition(String id, String action, ActionRequest input, Authentication auth) {
        return store.tx(() -> {
            Version v = store.version(id,true); read(v,auth);
            if (v.revision() != input.revision()) throw conflict();
            String status;
            switch(action) {
                case "request-review" -> {
                    owner(v,auth); expected(v,input.revision(),Status.VALIDATED);
                    if (!Objects.equals(v.contentHash(),v.validatedHash())) throw conflict();
                    status="IN_REVIEW";
                }
                case "publish", "reject" -> {
                    expected(v,input.revision(),Status.IN_REVIEW);
                    if (!review(auth) || v.authorId().equals(actor(auth)))
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,"An independent reviewer or admin must approve this version.");
                    if (input.note()==null || input.note().strip().length()<10) throw bad("Write a review note of at least 10 characters.");
                    if (!Objects.equals(v.contentHash(),v.validatedHash()) || v.validation()==null || !v.validation().passed()) throw conflict();
                    status=action.equals("publish") ? "PUBLISHED" : "DRAFT";
                    store.database().update("UPDATE question_versions SET reviewer_id=?,review_note=? WHERE id=?",actor(auth),input.note(),id);
                    if (action.equals("publish")) {
                        store.database().queryForObject("SELECT id FROM studio_questions WHERE id=? FOR UPDATE",String.class,v.questionId());
                        var published = store.database().queryForList("SELECT v.version_number FROM studio_questions q JOIN question_versions v ON v.id=q.published_version_id WHERE q.id=?",Integer.class,v.questionId());
                        if (!published.isEmpty() && published.getFirst() >= v.number()) throw conflict();
                        store.database().update("UPDATE studio_questions SET published_version_id=? WHERE id=?",id,v.questionId());
                    }
                }
                case "verify" -> {
                    expected(v,input.revision(),Status.PUBLISHED);
                    if(!review(auth) || v.authorId().equals(actor(auth)))
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,"An independent reviewer is required for verification.");
                    if(input.note()==null || input.note().strip().length()<30) throw bad("Document the difficulty, edge-case and coverage review in at least 30 characters.");
                    List<String> checks=verificationErrors(v);
                    if(!checks.isEmpty()) throw bad(String.join(" ",checks));
                    store.database().update("UPDATE question_versions SET verified=TRUE,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
                    store.audit(actor(auth),"QUALITY_VERIFIED",v.questionId(),id,null,input.note());
                    return store.version(id,false);
                }
                case "archive" -> {
                    if (!role(auth,"ADMIN")) owner(v,auth);
                    if (v.status()==Status.VALIDATING) throw conflict();
                    status="ARCHIVED";
                    store.database().update("UPDATE studio_questions SET published_version_id=NULL WHERE id=? AND published_version_id=?",v.questionId(),id);
                }
                case "recover-validation" -> {
                    owner(v,auth); expected(v,input.revision(),Status.VALIDATING);
                    java.sql.Timestamp started = store.database().queryForObject("SELECT updated_at FROM question_versions WHERE id=?",java.sql.Timestamp.class,id);
                    if (started.toInstant().isAfter(Instant.now().minusSeconds(300))) throw conflict();
                    status="DRAFT";
                }
                default -> throw bad("Unknown publishing action.");
            }
            store.database().update("UPDATE question_versions SET status=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?",status,id);
            if (status.equals("DRAFT")) store.database().update("UPDATE question_versions SET validated_hash=NULL,validation_report=NULL WHERE id=?",id);
            store.audit(actor(auth),action.toUpperCase(Locale.ROOT).replace('-','_'),v.questionId(),id,null,
                input.note()==null || input.note().isBlank() ? status : input.note());
            return store.version(id,false);
        });
    }
    record Page(List<PublicQuestion> items, long total, int page, int size) {}
    Page published(Type type, Difficulty difficulty, SourceFilter source, boolean verified, String query, String topic, int page, int size) {
        if (page<0 || page>10000 || size<1 || size>50 || query.length()>100 || topic.length()>50) throw bad("Invalid question filters.");
        String where = " FROM studio_questions q JOIN question_versions v ON v.id=q.published_version_id WHERE v.status='PUBLISHED'";
        List<Object> args = new ArrayList<>();
        if (type!=null) { where+=" AND v.type=?"; args.add(type.name()); }
        if (difficulty!=null) { where+=" AND v.difficulty=?"; args.add(difficulty.name()); }
        if(source==SourceFilter.AI_ASSISTED) where+=" AND v.ai_assisted=TRUE";
        else if(source!=null) { where+=" AND q.source=?";args.add(source.name()); }
        if(verified) where+=" AND v.verified=TRUE";
        if (!query.isBlank()) { where+=" AND LOWER(v.title) LIKE ?"; args.add("%"+query.toLowerCase(Locale.ROOT)+"%"); }
        if (!topic.isBlank()) { where+=" AND v.topics_text LIKE ?"; args.add("%|"+topic.toLowerCase(Locale.ROOT)+"|%"); }
        Long total = store.database().queryForObject("SELECT COUNT(*)"+where,Long.class,args.toArray());
        args.add(size); args.add(page*size);
        List<PublicQuestion> items = store.database().queryForList("SELECT v.id"+where+" ORDER BY v.created_at DESC LIMIT ? OFFSET ?",String.class,args.toArray())
            .stream().map(id -> publicView(store.version(id,false))).toList();
        return new Page(items,total,page,size);
    }
    PublicQuestion question(String question) { return publicView(store.version(store.current(question),false)); }
    record SampleRun(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=36) String versionId,
                     @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=50) String exampleId,
                     @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=30) String language,
                     @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=24000) String source) {}
    record SampleResult(String verdict, String stdout) {}

    SampleResult runSample(String questionId, SampleRun input, RunnerClient runner) {
        Version version = store.version(store.current(questionId), false);
        if (version.status() != Status.PUBLISHED || !version.id().equals(input.versionId())) throw conflict();
        Definition definition = version.definition();
        if ((definition.type() != Type.CODING && definition.type() != Type.DEBUGGING)
                || !definition.languages().contains(input.language())) throw bad("Choose a supported coding language.");
        TestCase example = definition.tests().stream()
                .filter(test -> test.visible() && test.id().equals(input.exampleId()))
                .findFirst().orElseThrow(() -> bad("Choose a public example."));
        if (version.validation() == null || !version.validation().passed()) throw RunnerClient.unavailable();
        var result = runner.run(definition, input.source(), input.language(), example.input(), version.validation().execution());
        return new SampleResult(result.verdict(), result.stdout());
    }
    PublicQuestion publicView(Version v) {
        Definition d = v.definition();
        return new PublicQuestion(v.questionId(),v.id(),v.number(),v.contentHash(),d.type(),d.difficulty(),d.title(),d.statement(),
            d.topics(),d.languages(),d.starterCode(),d.contextCode(),d.prompts().stream().map(p -> new PublicPrompt(p.id(),p.text(),p.format(),p.choices(),p.weight())).toList(),
            d.tests().stream().filter(TestCase::visible).map(t -> new PublicTest(t.id(),t.input(),t.expectedOutput())).toList(),d.timeLimitMs(),d.memoryLimitMb(),v.source(),v.authorName(),v.verified(),d.aiAssisted());
    }
    private List<String> verificationErrors(Version v) {
        Definition d=v.definition();List<String> errors=new ArrayList<>();
        if(v.validation()==null || !v.validation().passed() || !v.contentHash().equals(v.validatedHash())) errors.add("A matching passed validation is required.");
        if(d.learnerExplanation().strip().length()<80) errors.add("Add a substantive learner explanation before review.");
        if(d.failureCases().stream().map(f->store.encode(f.answers())+f.source()+f.language()).distinct().count()<2)
            errors.add("Two distinct intended failure fixtures are required.");
        if(d.type()==Type.COMPREHENSION && d.prompts().size()<2) errors.add("Verification requires at least two independent prompts.");
        if(d.type()!=Type.COMPREHENSION && (d.tests().size()<4 || d.tests().stream().filter(t->!t.visible()).count()<2))
            errors.add("Verification requires four cases including two hidden edge cases.");
        return errors;
    }
    private String existing(String actor, String key, String hash) {
        var rows = store.database().queryForList("SELECT id,request_hash FROM question_submissions WHERE user_id=? AND request_key=?",actor,key);
        if (rows.isEmpty()) return null;
        if (!hash.equals(rows.getFirst().get("request_hash"))) throw conflict();
        return (String)rows.getFirst().get("id");
    }
    Submission submit(String question, Answer answer, String key, Authentication auth) {
        String user = actor(auth);
        if (key==null || !key.matches("[a-zA-Z0-9_-]{8,80}")) throw bad("Provide an Idempotency-Key with 8–80 letters, digits, - or _.");
        String requestHash = hash(question + "\n" + store.encode(answer));
        String previous = existing(user,key,requestHash);
        if (previous!=null) return store.submission(previous);
        String id=UUID.randomUUID().toString();
        Version v;
        try { v = store.tx(() -> {
            Version version=store.version(answer.versionId(),true);
            if (existing(user,key,requestHash)!=null) return null;
            if (!version.questionId().equals(question) || version.status()!=Status.PUBLISHED || !store.current(question).equals(version.id())) throw conflict();
            Long recent=store.database().queryForObject("SELECT COUNT(*) FROM question_submissions WHERE user_id=? AND created_at>?",Long.class,user,
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)));
            if (recent>=10) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Limit reached. Try again in a minute.");
            store.database().update("""
                INSERT INTO question_submissions (id,user_id,version_id,request_key,request_hash,answer,state,evaluator_version,content_hash)
                VALUES (?,?,?,?,?,?,'EVALUATING',?,?)
                """,id,user,version.id(),key,requestHash,store.encode(answer),evaluators.get(version.definition().type()).version(),version.contentHash());
            store.audit(user,"SUBMISSION_CREATED",question,version.id(),id,"Immutable content " + version.contentHash());
            return version;
        }); } catch (DuplicateKeyException duplicate) {
            String concurrent = existing(user,key,requestHash);
            if (concurrent == null) throw duplicate;
            return store.submission(concurrent);
        }
        if (v == null) return store.submission(existing(user,key,requestHash));
        try {
            QuestionEvaluator evaluator=evaluators.get(v.definition().type());
            if (v.validation()==null || !evaluator.version().equals(v.validation().evaluatorVersion())) throw RunnerClient.unavailable();
            Grade result=evaluator.evaluate(v.definition(),answer,v.validation().execution());
            store.tx(() -> {
                store.database().update("UPDATE question_submissions SET state='COMPLETED',result=? WHERE id=?",store.encode(result),id);
                store.audit(user,"SUBMISSION_EVALUATED",question,v.id(),id,result.verdict()); return null;
            });
        } catch (Exception error) {
            store.tx(() -> {
                store.database().update("UPDATE question_submissions SET state='ERROR' WHERE id=?",id);
                store.audit(user,"SUBMISSION_ERROR",question,v.id(),id,"Evaluation did not complete. No grade assigned."); return null;
            });
        }
        return store.submission(id);
    }
    Object result(String id, Authentication auth) {
        String user=actor(auth);
        String owner=store.database().queryForList("SELECT user_id FROM question_submissions WHERE id=?",String.class,id).stream().findFirst().orElseThrow(QuestionService::missing);
        if (!owner.equals(user) && !role(auth,"ADMIN")) throw missing();
        Submission submission=store.submission(id);
        return Map.of("submission",submission,"question",publicView(store.version(submission.versionId(),false)));
    }
    List<Submission> history(Authentication auth) {
        String user=actor(auth);
        return store.database().queryForList("SELECT id FROM question_submissions WHERE user_id=? ORDER BY created_at DESC LIMIT 100",String.class,user)
            .stream().map(store::submission).toList();
    }
    record Replay(String submissionId, boolean reproduced, Grade result) {}
    Replay replay(String id, Authentication auth) {
        String actor=actor(auth);
        if (!role(auth,"ADMIN")) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"An admin role is required to replay stored submissions.");
        Submission original=store.submission(id);
        if (!original.state().equals("COMPLETED")) throw conflict();
        Version v=store.version(original.versionId(),false);
        QuestionEvaluator evaluator=evaluators.get(v.definition().type());
        if (!evaluator.version().equals(original.evaluatorVersion())) throw RunnerClient.unavailable();
        Answer answer=store.decode(store.database().queryForObject("SELECT answer FROM question_submissions WHERE id=?",String.class,id),Answer.class);
        Grade grade=evaluator.evaluate(v.definition(),answer,v.validation().execution());
        boolean same=grade.equals(original.result());
        store.tx(()->{store.audit(actor,"SUBMISSION_REPLAYED",v.questionId(),v.id(),id,same?"Original result reproduced with its pinned evaluator and snapshot.":"Replay differs from the stored result; original result retained.");return null;});
        return new Replay(id,same,grade);
    }
    List<Map<String,Object>> audit(String version, Authentication auth) {
        Version v=getVersion(version,auth);
        return store.database().queryForList("SELECT actor_id,action,detail,created_at FROM question_audit WHERE question_id=? ORDER BY created_at",v.questionId());
    }
}

