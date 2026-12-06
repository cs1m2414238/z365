ALTER TABLE platform_accounts ADD COLUMN self_reported_rating INTEGER
    CHECK (self_reported_rating IS NULL OR (self_reported_rating >= 0 AND platform = 'leetcode'));
