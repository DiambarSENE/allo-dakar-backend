-- Messages de visiteurs sans compte : l'équipe les rappelle par téléphone puis les marque comme traités.
ALTER TABLE support_messages ADD COLUMN handled_at TIMESTAMP WITH TIME ZONE;
CREATE INDEX idx_support_messages_guest_pending ON support_messages (phone_number)
    WHERE user_id IS NULL AND from_staff = FALSE AND handled_at IS NULL;
