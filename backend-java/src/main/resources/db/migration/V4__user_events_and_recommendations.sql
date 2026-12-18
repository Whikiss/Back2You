CREATE TABLE user_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(20) NOT NULL,
    item_id BIGINT UNSIGNED NULL,
    search_query VARCHAR(120) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    CONSTRAINT fk_user_events_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_events_item FOREIGN KEY (item_id) REFERENCES items (id),
    CONSTRAINT ck_user_events_type CHECK (event_type IN ('VIEW', 'SEARCH', 'CLAIM', 'PUBLISH')),
    INDEX ix_user_events_user_created (user_id, created_at, id),
    INDEX ix_user_events_item (item_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
