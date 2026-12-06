ALTER TABLE studio_questions ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'COMMUNITY'
 CHECK (source IN ('OFFICIAL','COMMUNITY'));
ALTER TABLE studio_questions ADD COLUMN author_name VARCHAR(150) NOT NULL DEFAULT 'Z365 contributor';
ALTER TABLE question_versions ADD COLUMN ai_assisted BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE question_versions ADD COLUMN verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE question_versions ADD COLUMN duplicate_key VARCHAR(64);
UPDATE question_versions SET ai_assisted=TRUE WHERE REPLACE(definition,' ','') LIKE '%"aiAssisted":true%';
UPDATE studio_questions SET author_name=COALESCE((SELECT username FROM users WHERE id=author_id),'Z365 contributor');
CREATE INDEX question_source_filter ON studio_questions(source);
CREATE INDEX question_duplicate_check ON question_versions(duplicate_key);
CREATE TABLE question_collection_imports (
 collection_id VARCHAR(100) PRIMARY KEY,
 author_id VARCHAR(36) NOT NULL,
 imported_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
