-- A single local consumer with a durable inbox and a count of orders and units.
CREATE TABLE order_inbox (
    event_id text PRIMARY KEY REFERENCES orders_outbox(event_id)
);

CREATE TABLE order_totals (
    singleton boolean PRIMARY KEY CHECK (singleton),
    order_count bigint NOT NULL,
    units bigint NOT NULL
);
INSERT INTO order_totals VALUES (true, 0, 0);

CREATE FUNCTION consume_order(p_event_id text) RETURNS boolean
LANGUAGE plpgsql AS $$
DECLARE
    message jsonb;
BEGIN
    SELECT payload INTO STRICT message FROM orders_outbox
        WHERE event_id = p_event_id AND event_type = 'OrderPlaced';
    INSERT INTO order_inbox VALUES (p_event_id) ON CONFLICT (event_id) DO NOTHING;
    IF NOT FOUND THEN
        RETURN false;
    END IF;
    UPDATE order_totals SET order_count = order_count + 1,
                            units = units + (message->>'quantity')::integer;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Missing projection row';
    END IF;
    RETURN true;
END
$$;
