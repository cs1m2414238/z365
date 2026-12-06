package com.z365.coreapi.questions;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.sql.Timestamp;
import java.time.Instant;

@Component
@EnableScheduling
@ConditionalOnProperty(name="spring.flyway.enabled",havingValue="true",matchIfMissing=true)
class QuestionRecovery {
    private final QuestionStore store;
    QuestionRecovery(QuestionStore store){this.store=store;}
    @Scheduled(initialDelay=60000,fixedDelay=60000)
    void recover(){
        Timestamp cutoff=Timestamp.from(Instant.now().minusSeconds(300));
        store.tx(()->{
            for(String id:store.database().queryForList("SELECT id FROM question_versions WHERE status='VALIDATING' AND updated_at<? FOR UPDATE",String.class,cutoff)){
                var v=store.version(id,false);
                store.database().update("UPDATE question_versions SET status='DRAFT',revision=revision+1,validated_hash=NULL,validation_report=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
                store.audit("SYSTEM","VALIDATION_INTERRUPTED",v.questionId(),id,null,"Validation lease expired; new validation required.");
            }
            for(String id:store.database().queryForList("SELECT id FROM question_submissions WHERE state='EVALUATING' AND created_at<? FOR UPDATE",String.class,cutoff)){
                var submission=store.submission(id);
                var v=store.version(submission.versionId(),false);
                store.database().update("UPDATE question_submissions SET state='ERROR' WHERE id=?",id);
                store.audit("SYSTEM","SUBMISSION_INTERRUPTED",v.questionId(),v.id(),id,"Evaluation lease expired. No grade assigned.");
            }
            return null;
        });
    }
}
