-- Phase 2: the map is made only of providers and their products. The hand-made components leave, with their
-- history (decided with Leony). status_event now records the changes of a product.
--   status       UP, DOWN, SLEEPING or PRESENT (the product's status when the change happened)
--   occurred_at  DOWN: when the outage started; otherwise when it was seen
--   detail_code  the message key of the provider's explanation (e.g. detail.http-status), or null
--   detail_args  its arguments, one per line
DROP TABLE status_event;
DROP TABLE component;

CREATE TABLE status_event (
    id          UUID PRIMARY KEY,
    product_id  UUID         NOT NULL REFERENCES provider_product (id) ON DELETE CASCADE,
    status      VARCHAR(20)  NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    detail_code VARCHAR(80),
    detail_args VARCHAR(300)
);

CREATE INDEX status_event_product_ix ON status_event (product_id, occurred_at DESC);
