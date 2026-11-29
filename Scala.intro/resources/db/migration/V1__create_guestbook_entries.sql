CREATE TABLE guestbook_entries (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    message VARCHAR(500) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) BETWEEN 1 AND 50),
    CONSTRAINT message_not_blank CHECK (CHAR_LENGTH(TRIM(message)) BETWEEN 1 AND 500),
    INDEX entries_newest (created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
