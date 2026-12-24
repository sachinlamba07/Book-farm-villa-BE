-- Mobile push notifications: one row per device FCM token.
-- Same login can have several devices; a token belongs to exactly one
-- user at a time (re-registering after a different login moves it).
CREATE TABLE device_tokens (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token VARCHAR(512) NOT NULL UNIQUE,
    platform VARCHAR(20) NOT NULL DEFAULT 'ANDROID',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_device_tokens_user_id ON device_tokens(user_id);
