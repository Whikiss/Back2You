CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(254) UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    contact_text VARCHAR(255) NOT NULL DEFAULT '',
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_user_id BIGINT NOT NULL REFERENCES users(id),
    item_type VARCHAR(20) NOT NULL,
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    title VARCHAR(120) NOT NULL,
    description CLOB NOT NULL,
    category VARCHAR(80) NOT NULL,
    location_text VARCHAR(255) NOT NULL,
    occurred_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE claims (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL REFERENCES items(id),
    claimant_user_id BIGINT NOT NULL REFERENCES users(id),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    proof_text VARCHAR(2000) NOT NULL,
    owner_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    claimant_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_claims_item_claimant UNIQUE (item_id, claimant_user_id)
);

CREATE TABLE item_images (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 item_id BIGINT NOT NULL,
 storage_key VARCHAR(80) NOT NULL UNIQUE,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (item_id) REFERENCES items(id)
);
CREATE TABLE item_vision_features (
 image_id BIGINT PRIMARY KEY,
 item_id BIGINT NOT NULL,
 model VARCHAR(100) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0,
 features_json CLOB NULL,
 error_text VARCHAR(500) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (image_id) REFERENCES item_images(id),
 FOREIGN KEY (item_id) REFERENCES items(id),
 CONSTRAINT ck_vision_status CHECK (status IN ('PENDING', 'PROCESSING', 'DONE', 'FAILED')),
 INDEX ix_vision_status_updated (status, updated_at),
 INDEX ix_vision_item (item_id)
);
CREATE TABLE notifications (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 event_key VARCHAR(160) NOT NULL,
 title VARCHAR(120) NOT NULL,
 body TEXT NOT NULL,
 item_id BIGINT NULL,
 is_read BOOLEAN NOT NULL DEFAULT FALSE,
 mail_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 mail_attempts INT NOT NULL DEFAULT 0,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE (user_id,event_key),
 FOREIGN KEY (user_id) REFERENCES users(id),
 INDEX ix_notifications_mail (mail_status,updated_at),
 INDEX ix_notifications_user (user_id,id)
);
CREATE TABLE match_jobs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 item_id BIGINT NOT NULL,
 state VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 attempts INT NOT NULL DEFAULT 0,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (item_id) REFERENCES items(id),
 INDEX ix_match_jobs_state (state,updated_at)
);
CREATE TABLE user_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 event_type VARCHAR(20) NOT NULL,
 item_id BIGINT NULL,
 search_query VARCHAR(120) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (user_id) REFERENCES users(id),
 FOREIGN KEY (item_id) REFERENCES items(id),
 CONSTRAINT ck_user_events_type CHECK (event_type IN ('VIEW', 'SEARCH', 'CLAIM', 'PUBLISH')),
 INDEX ix_user_events_user_created (user_id, created_at, id),
 INDEX ix_user_events_item (item_id)
);
CREATE TABLE reports (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 item_id BIGINT NOT NULL,
 reporter_id BIGINT NOT NULL,
 reason VARCHAR(2000) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 resolution VARCHAR(1000) NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (item_id) REFERENCES items(id),
 FOREIGN KEY (reporter_id) REFERENCES users(id)
);
CREATE TABLE audit_logs (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 actor_id BIGINT NOT NULL,
 action VARCHAR(80) NOT NULL,
 target_id BIGINT NOT NULL,
 reason VARCHAR(1000) NOT NULL,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

