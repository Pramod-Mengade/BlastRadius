CREATE TABLE IF NOT EXISTS scans (
    id UUID PRIMARY KEY,
    project VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE,
    failure VARCHAR(64),
    report TEXT
);
CREATE INDEX IF NOT EXISTS scans_history ON scans (created_at DESC, id);
