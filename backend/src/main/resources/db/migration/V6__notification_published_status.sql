-- Emails go through Kafka (D9 still holds: the table is the outbox).
-- PENDING -> PUBLISHED (handed to the Kafka topic) -> SENT, or FAILED after the last retry.
ALTER TABLE notifications DROP CONSTRAINT notifications_status_check;
ALTER TABLE notifications
    ADD CONSTRAINT notifications_status_check CHECK (status IN ('PENDING', 'PUBLISHED', 'SENT', 'FAILED'));

-- When the email was handed to Kafka.
ALTER TABLE notifications ADD COLUMN published_at timestamptz;
