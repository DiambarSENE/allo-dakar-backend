CREATE TABLE support_messages (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id),
    phone_number VARCHAR(30) NOT NULL,
    message VARCHAR(2000) NOT NULL,
    from_staff BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_support_messages_user_created ON support_messages(user_id, created_at);
