package com.z365.coreapi.questions;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import java.util.function.Supplier;
import static com.z365.coreapi.questions.QuestionModel.*;

@Repository
class QuestionStore {
    private final JdbcTemplate db;
    final JsonMapper json;
    final TransactionTemplate transaction;
    QuestionStore(JdbcTemplate db, JsonMapper json, PlatformTransactionManager manager) {
        this.db = db; this.json = json; this.transaction = new TransactionTemplate(manager);
    }
    JdbcTemplate database() { return db; }
    <T> T tx(Supplier<T> work) { return transaction.execute(status -> work.get()); }
    String encode(Object value) { return json.writeValueAsString(value); }
    <T> T decode(String value, Class<T> type) { return value == null ? null : json.readValue(value, type); }
    Version version(String id, boolean lock) {
        return db.query("""
            SELECT v.*, q.author_id, q.source, q.author_name FROM question_versions v JOIN studio_questions q ON q.id=v.question_id
            WHERE v.id=?
            """ + (lock ? " FOR UPDATE" : ""), (row, index) -> new Version(
                row.getString("id"), row.getString("question_id"), row.getInt("version_number"),
                row.getInt("revision"), row.getString("author_id"), Status.valueOf(row.getString("status")),
                row.getString("content_hash"), decode(row.getString("definition"), Definition.class),
                decode(row.getString("validation_report"), ValidationReport.class), row.getString("validated_hash"),
                row.getString("reviewer_id"), row.getString("review_note"), Source.valueOf(row.getString("source")),
                row.getString("author_name"), row.getBoolean("verified")), id).stream().findFirst()
                .orElseThrow(QuestionService::missing);
    }
    String current(String questionId) {
        return db.query("SELECT published_version_id FROM studio_questions WHERE id=?",
            (row,i) -> row.getString(1), questionId).stream().filter(Objects::nonNull).findFirst().orElseThrow(QuestionService::missing);
    }
    void audit(String actor, String action, String question, String version, String submission, String detail) {
        db.update("INSERT INTO question_audit (id,actor_id,action,question_id,version_id,submission_id,detail) VALUES (?,?,?,?,?,?,?)",
            UUID.randomUUID().toString(), actor, action, question, version, submission, detail);
    }
    Submission submission(String id) {
        return db.query("SELECT * FROM question_submissions WHERE id=?", (row,i) -> new Submission(
            row.getString("id"), row.getString("version_id"), row.getString("state"), row.getString("content_hash"),
            row.getString("evaluator_version"), decode(row.getString("result"), Grade.class),
            row.getTimestamp("created_at").toInstant().toString()), id).stream().findFirst().orElseThrow(QuestionService::missing);
    }
}
