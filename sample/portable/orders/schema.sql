-- Sample-owned PostgreSQL schema. Install once in a new database.
CREATE TABLE orders (
    order_id text PRIMARY KEY,
    quantity integer NOT NULL CHECK (quantity > 0)
);

CREATE TABLE orders_outbox (
    event_id text PRIMARY KEY,
    aggregate_id text NOT NULL REFERENCES orders(order_id),
    event_type text NOT NULL,
    payload jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (aggregate_id, event_type)
);

-- order_id is the command key. The winner inserts the immutable order and
-- event in a single transaction. Under READ COMMITTED, a competing insert
-- waits for the winner and the next statement sees the committed quantity.
CREATE FUNCTION place_order(p_id text, p_quantity integer) RETURNS text
LANGUAGE plpgsql AS $$
BEGIN
    IF p_quantity <= 0 OR length(p_id) > 128 THEN
        RETURN 'invalid';
    END IF;
    INSERT INTO orders VALUES (p_id, p_quantity) ON CONFLICT (order_id) DO NOTHING;
    IF FOUND THEN
        INSERT INTO orders_outbox (event_id, aggregate_id, event_type, payload)
        VALUES ('order-placed:' || p_id, p_id, 'OrderPlaced',
                jsonb_build_object('orderId', p_id, 'quantity', p_quantity));
    ELSIF (SELECT quantity FROM orders WHERE order_id = p_id) <> p_quantity THEN
        RETURN 'conflict';
    END IF;
    RETURN 'accepted';
END
$$;
