-- Per-stream writers serialize before appending. The identity only orders events inside that stream.
CREATE INDEX IF NOT EXISTS stream_events ON ${durable.namespace}.outbox (aggregate_id, event_id);
-- Every terminal event records a complete state image, including a null compensation tombstone.
-- A checkpoint points to that immutable image. The pointer can be dropped without losing state.
CREATE TABLE IF NOT EXISTS ${durable.namespace}.checkpoints (
    aggregate_id text PRIMARY KEY,
    event_id bigint NOT NULL REFERENCES ${durable.namespace}.outbox
);

CREATE OR REPLACE FUNCTION ${durable.namespace}.rehydrate(object_id text, use_snapshot boolean DEFAULT true)
RETURNS TABLE(version integer, payload jsonb, pending_command text, previous_payload jsonb)
LANGUAGE plpgsql STRICT STABLE SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    message outbox%ROWTYPE;
    checkpoint_id bigint;
    awaiting_request boolean := false;
BEGIN
    version := 0;
<#if durable.snapshotFrequency??>
    IF use_snapshot THEN
        SELECT e.* INTO message FROM checkpoints c JOIN outbox e USING (event_id)
        WHERE c.aggregate_id = object_id;
        IF FOUND THEN
            IF message.aggregate_id <> object_id OR message.schema_version <> ${durable.version}
               OR message.event_name NOT IN ('${durable.completed}', '${durable.compensated}') THEN
                RAISE EXCEPTION 'Invalid aggregate checkpoint';
            END IF;
            checkpoint_id := message.event_id;
            version := message.version;
            payload := message.payload;
        END IF;
    END IF;
</#if>
    FOR message IN SELECT e.* FROM outbox e WHERE e.aggregate_id = object_id
        AND e.event_id > coalesce(checkpoint_id, 0) ORDER BY e.event_id
    LOOP
        IF message.schema_version <> ${durable.version} THEN
            RAISE EXCEPTION 'Unsupported aggregate event schema';
        END IF;
        IF pending_command IS NULL AND message.event_name = '${durable.saved}'
                AND message.version = version + 1
                AND message.payload ->> 'commandId' = message.command_id
                AND message.payload ->> 'id' = object_id
                AND message.payload ->> 'expectedVersion' = version::text THEN
            previous_payload := payload;
            payload := message.payload;
            version := message.version;
            pending_command := message.command_id;
            awaiting_request := true;
        ELSIF awaiting_request AND message.event_name = '${durable.requested}'
                AND message.command_id = pending_command AND message.version = version
                AND message.payload = payload THEN
            awaiting_request := false;
        ELSIF NOT awaiting_request AND message.command_id = pending_command
              AND ((message.event_name = '${durable.completed}' AND message.version = version
                    AND message.payload = payload)
                OR (message.event_name = '${durable.compensated}' AND message.version = version + 1
                    AND message.payload IS NOT DISTINCT FROM previous_payload)) THEN
            payload := message.payload;
            version := message.version;
            pending_command := NULL;
            previous_payload := NULL;
        ELSE
            RAISE EXCEPTION 'Invalid aggregate event sequence';
        END IF;
    END LOOP;
    IF awaiting_request THEN RAISE EXCEPTION 'Incomplete aggregate event pair'; END IF;
    IF version > 0 THEN RETURN NEXT; END IF;
END
$body$;

-- Rebuild the replaceable write cache inside the command transaction. Return the in-flight undo image.
CREATE OR REPLACE FUNCTION ${durable.namespace}.restore_aggregate(object_id text) RETURNS jsonb
LANGUAGE plpgsql STRICT SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    recovered record;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('${durable.namespace}.history'), hashtext(object_id));
    SELECT * INTO recovered FROM rehydrate(object_id);
    IF NOT FOUND THEN
        DELETE FROM aggregates WHERE id = object_id;
        RETURN NULL;
    END IF;
    INSERT INTO aggregates AS a (id, version, payload, pending_command)
    VALUES (object_id, recovered.version, recovered.payload, recovered.pending_command)
    ON CONFLICT (id) DO UPDATE SET version = excluded.version, payload = excluded.payload,
        pending_command = excluded.pending_command
    WHERE (a.version, a.payload, a.pending_command) IS DISTINCT FROM
        (excluded.version, excluded.payload, excluded.pending_command);
    RETURN recovered.previous_payload;
END
$body$;
