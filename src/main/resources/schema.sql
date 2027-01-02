CREATE TABLE IF NOT EXISTS scans (
                                     id CHAR(36) PRIMARY KEY,
    project VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at TIMESTAMP(6) NULL DEFAULT NULL,
    failure VARCHAR(64),
    report LONGTEXT,
    INDEX scans_history (created_at DESC, id)
    );