CREATE TABLE studio_questions (
 id VARCHAR(36) PRIMARY KEY, author_id VARCHAR(36) NOT NULL,
 published_version_id VARCHAR(36), created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE question_versions (
 id VARCHAR(36) PRIMARY KEY, question_id VARCHAR(36) NOT NULL REFERENCES studio_questions(id),
 version_number INTEGER NOT NULL CHECK (version_number > 0),
 revision INTEGER NOT NULL DEFAULT 1 CHECK (revision > 0),
 type VARCHAR(20) NOT NULL CHECK (type IN ('CODING','COMPREHENSION','DEBUGGING','TESTING','ENGINEERING')),
 status VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT','VALIDATING','VALIDATED','IN_REVIEW','PUBLISHED','ARCHIVED')),
 definition TEXT NOT NULL, content_hash VARCHAR(64) NOT NULL,
 title VARCHAR(150) NOT NULL, difficulty VARCHAR(20) NOT NULL, topics_text TEXT NOT NULL,
 validation_report TEXT, validated_hash VARCHAR(64), reviewer_id VARCHAR(36), review_note TEXT,
 created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(question_id, version_number)
);
ALTER TABLE studio_questions ADD CONSTRAINT question_published_version_fk
 FOREIGN KEY (published_version_id) REFERENCES question_versions(id);
CREATE TABLE question_submissions (
 id VARCHAR(36) PRIMARY KEY, user_id VARCHAR(36) NOT NULL,
 version_id VARCHAR(36) NOT NULL REFERENCES question_versions(id),
 request_key VARCHAR(80) NOT NULL, request_hash VARCHAR(64) NOT NULL,
 answer TEXT NOT NULL, result TEXT,
 state VARCHAR(20) NOT NULL CHECK (state IN ('EVALUATING','COMPLETED','ERROR')),
 evaluator_version VARCHAR(100) NOT NULL, content_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE(user_id, request_key)
);
CREATE TABLE question_audit (
 id VARCHAR(36) PRIMARY KEY, actor_id VARCHAR(36) NOT NULL, action VARCHAR(40) NOT NULL,
 question_id VARCHAR(36), version_id VARCHAR(36), submission_id VARCHAR(36),
 detail VARCHAR(2000) NOT NULL, created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX question_versions_question ON question_versions(question_id, version_number DESC);
CREATE INDEX question_submissions_owner ON question_submissions(user_id, created_at DESC);
CREATE INDEX question_audit_question ON question_audit(question_id, created_at);

