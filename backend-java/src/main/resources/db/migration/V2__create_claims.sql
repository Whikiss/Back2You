CREATE TABLE claims (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    item_id BIGINT UNSIGNED NOT NULL,
    claimant_user_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    proof_text VARCHAR(2000) NOT NULL,
    owner_confirmed TINYINT(1) NOT NULL DEFAULT 0,
    claimant_confirmed TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    CONSTRAINT fk_claims_item FOREIGN KEY (item_id)
        REFERENCES items (id) ON DELETE RESTRICT,
    CONSTRAINT fk_claims_claimant FOREIGN KEY (claimant_user_id)
        REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uq_claims_item_claimant UNIQUE (item_id, claimant_user_id),
    CONSTRAINT ck_claims_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'COMPLETED')),
    INDEX ix_claims_item_status (item_id, status, created_at),
    INDEX ix_claims_claimant_created (claimant_user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE items DROP CHECK ck_items_status;
ALTER TABLE items ADD CONSTRAINT ck_items_status
    CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RETURNED', 'CLOSED'));
