CREATE TABLE item_vision_features (
    image_id BIGINT NOT NULL,
    item_id BIGINT UNSIGNED NOT NULL,
    model VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    features_json TEXT NULL,
    error_text VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (image_id),
    CONSTRAINT fk_vision_image FOREIGN KEY (image_id) REFERENCES item_images (id),
    CONSTRAINT fk_vision_item FOREIGN KEY (item_id) REFERENCES items (id),
    CONSTRAINT ck_vision_status CHECK (status IN ('PENDING', 'PROCESSING', 'DONE', 'FAILED')),
    INDEX ix_vision_status_updated (status, updated_at),
    INDEX ix_vision_item (item_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
