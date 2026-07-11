CREATE TABLE IF NOT EXISTS notifications (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID NOT NULL,
    channel      VARCHAR(10) NOT NULL,
    status       VARCHAR(10) NOT NULL,
    priority     VARCHAR(10) NOT NULL,
    subject      VARCHAR(255),
    body         TEXT NOT NULL,
    recipient    VARCHAR(320),
    created_at   TIMESTAMP NOT NULL,
    sent_at      TIMESTAMP,
    read_at      TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_id
    ON notifications(user_id);

CREATE INDEX IF NOT EXISTS idx_notifications_status
    ON notifications(status);

CREATE INDEX IF NOT EXISTS idx_notifications_user_id_channel
    ON notifications(user_id, channel);

CREATE INDEX IF NOT EXISTS idx_notifications_created_at
    ON notifications(created_at DESC);

-- Idempotencia del consumer de arqui.order.events (fase 3, patron order-ms):
-- un OrderPaid procesado no se re-procesa aunque el relay lo re-entregue (at-least-once).
CREATE TABLE IF NOT EXISTS processed_events (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMP NOT NULL DEFAULT now()
);
