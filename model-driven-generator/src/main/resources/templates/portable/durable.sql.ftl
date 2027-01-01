<#assign history = (durable.persistence!"") == "EVENT_SOURCED">
-- PostgreSQL 17. Apply as the schema owner using a transaction. Use READ COMMITTED.
-- Keep the event vocabulary stable across retries, releases and projection rebuilds.
CREATE SCHEMA IF NOT EXISTS ${durable.namespace};

CREATE TABLE IF NOT EXISTS ${durable.namespace}.contract (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    fingerprint text NOT NULL CHECK (fingerprint ~ '^[0-9a-f]{64}$'),
    events text[] NOT NULL,
    schema_version integer NOT NULL CHECK (schema_version > 0)
);

INSERT INTO ${durable.namespace}.contract (fingerprint, events, schema_version)
VALUES ('${durable.contract}', ARRAY['${durable.saved}', '${durable.requested}', '${durable.completed}', '${durable.compensated}'], ${durable.version})
ON CONFLICT DO NOTHING;

DO $contract$
BEGIN
    IF NOT EXISTS (
        SELECT FROM ${durable.namespace}.contract
        WHERE fingerprint = '${durable.contract}'
          AND events = ARRAY['${durable.saved}', '${durable.requested}', '${durable.completed}', '${durable.compensated}']
          AND schema_version = ${durable.version}
    ) THEN
        RAISE EXCEPTION 'Portable event contract changed. Migrate the stored history before upgrading.';
    END IF;
END
$contract$;

-- A null payload is a tombstone. Keep its version to reject stale writes after compensation.
CREATE TABLE IF NOT EXISTS ${durable.namespace}.aggregates (
    id text PRIMARY KEY,
    version integer NOT NULL CHECK (version > 0),
    payload jsonb,
    pending_command text
);

CREATE TABLE IF NOT EXISTS ${durable.namespace}.sagas (
    command_id text PRIMARY KEY,
    aggregate_id text NOT NULL<#if !history> REFERENCES ${durable.namespace}.aggregates</#if>,
    payload jsonb NOT NULL,
    previous_payload jsonb,
    version integer NOT NULL CHECK (version > 0),
    status text NOT NULL CHECK (status IN ('pending', 'completed', 'compensated')),
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    resolved_at timestamptz,
<#if history>
    UNIQUE (command_id, aggregate_id),
</#if>
    UNIQUE (aggregate_id, version)
);
CREATE UNIQUE INDEX IF NOT EXISTS one_pending_per_aggregate
    ON ${durable.namespace}.sagas (aggregate_id) WHERE status = 'pending';

CREATE TABLE IF NOT EXISTS ${durable.namespace}.outbox (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    command_id text NOT NULL REFERENCES ${durable.namespace}.sagas,
    aggregate_id text NOT NULL<#if !history> REFERENCES ${durable.namespace}.aggregates</#if>,
    version integer NOT NULL CHECK (version > 0),
    event_name text NOT NULL,
    schema_version integer NOT NULL CHECK (schema_version > 0),
    payload jsonb,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
<#if history>
    FOREIGN KEY (command_id, aggregate_id) REFERENCES ${durable.namespace}.sagas (command_id, aggregate_id),
</#if>
    UNIQUE (command_id, event_name)
);

CREATE OR REPLACE FUNCTION ${durable.namespace}.reject_event_edit() RETURNS trigger
LANGUAGE plpgsql AS $body$
BEGIN
    RAISE EXCEPTION 'Portable events are append-only';
END
$body$;
CREATE OR REPLACE TRIGGER preserve_history
BEFORE UPDATE OR DELETE OR TRUNCATE ON ${durable.namespace}.outbox
FOR EACH STATEMENT EXECUTE FUNCTION ${durable.namespace}.reject_event_edit();

CREATE TABLE IF NOT EXISTS ${durable.namespace}.inbox (
    event_id bigint PRIMARY KEY REFERENCES ${durable.namespace}.outbox
);
CREATE TABLE IF NOT EXISTS ${durable.namespace}.projection (
    id text PRIMARY KEY,
    version integer NOT NULL CHECK (version > 0),
    payload jsonb
);
CREATE OR REPLACE VIEW ${durable.namespace}.projection_live AS
    SELECT id, version, payload FROM ${durable.namespace}.projection WHERE payload IS NOT NULL;

<#if publishReferences?? || referenceSources??>
<#include "remote-references.sql.ftl">
</#if>
<#if history>
<#include "aggregate-history.sql.ftl">

</#if>
<#if durable.childEdits!false>
<#include "aggregate-edit.sql.ftl">

</#if>
-- An acknowledged command keeps its original receipt even after its saga terminates.
-- A lock on the request key also serializes concurrent reuse across different aggregate IDs.
CREATE OR REPLACE FUNCTION ${durable.namespace}.submit<#if ops[0].rule!false>_checked</#if>(body jsonb, fingerprint text<#if ops[0].rule!false>, rule_status integer</#if>) RETURNS jsonb
LANGUAGE plpgsql SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    object_id text := body ->> 'id';
    request_id text := body ->> 'commandId';
    expected integer;
    inserted boolean := false;
    prior sagas%ROWTYPE;
    current_row aggregates%ROWTYPE;
    previous jsonb;
BEGIN
    IF $2 IS DISTINCT FROM '${durable.contract}' OR NOT EXISTS (
        SELECT FROM contract c WHERE c.fingerprint = $2
    ) THEN
        RAISE EXCEPTION 'Portable contract does not match the deployed service' USING ERRCODE = '22023';
    END IF;
    IF jsonb_typeof(body) IS DISTINCT FROM 'object'
<#if durable.tenancy??>
       OR body ->> 'tenant' IS DISTINCT FROM ('tenant:' || current_database())
</#if>
       OR body - ARRAY[<#list ops[0].inputs as field>'${field.name}'<#sep>, </#list>]::text[] <> '{}'::jsonb
<#include "aggregate-input.sql.ftl">
       OR length(object_id) > 256 OR length(request_id) > 256
       OR (body ->> 'expectedVersion') !~ '^(0|[1-9][0-9]{0,9})$'
       -- Leave room for both the accepted version and a possible compensation.
       OR (body -> 'expectedVersion') > '2147483645'::jsonb THEN
        RETURN jsonb_build_object('id', coalesce(object_id, ''), 'version', 0, 'status', 'invalid');
    END IF;
    expected := (body ->> 'expectedVersion')::integer;
    PERFORM pg_advisory_xact_lock(hashtext('${durable.namespace}.submit'), hashtext(request_id));
    SELECT * INTO prior FROM sagas WHERE command_id = request_id;
    IF FOUND THEN
        IF prior.payload = body<#if durable.childEdits!false> AND NOT EXISTS (SELECT FROM child_edits WHERE command_id = request_id)</#if> THEN
            RETURN jsonb_build_object('id', object_id, 'version', prior.version, 'status', 'accepted');
        END IF;
        RETURN jsonb_build_object('id', object_id, 'version',
<#if history>
            coalesce((SELECT version FROM rehydrate(object_id)), 0), 'status', 'conflict');
<#else>
            coalesce((SELECT version FROM aggregates WHERE id = object_id), 0), 'status', 'conflict');
</#if>
    END IF;

<#if ops[0].rule!false>
    -- The trusted application supplies the decision. A committed retry keeps its original receipt.
    IF rule_status IS DISTINCT FROM 200 THEN RETURN NULL; END IF;
</#if>
<#if durable.invariants??>
    -- Check the new state only after resolving retries, before changing the aggregate or its cache.
    IF NOT (
<#list durable.invariants as rule>
        (body ->> '${rule.left}')::integer ${rule.operator} <#if rule.rightField??>(body ->> '${rule.rightField}')::integer<#else>${rule.integerValue}</#if><#sep> AND</#sep>
</#list>
    ) THEN
        RETURN jsonb_build_object('id', object_id, 'version', 0, 'status', 'invalid');
    END IF;
</#if>
<#list ops[0].inputs as field>
<#if field.referenceNamespace??>
<#if !field.referenceNamespace?matches("mx_[a-z][a-z0-9_]{0,59}")>
<#stop "Invalid portable reference namespace">
</#if>
<#if field.referenceMaxAgeSeconds??>
    -- One MVCC snapshot of the local state and its last fully published observation.
    PERFORM 1 FROM reference_state r JOIN reference_refresh f USING (origin)
    WHERE r.origin = '${field.referenceNamespace}' AND r.aggregate_id = body ->> '${field.name}'
      AND r.live AND r.terminal AND f.receiver = current_database()
      AND clock_timestamp() BETWEEN f.observed_at AND f.observed_at + interval '${field.referenceMaxAgeSeconds?c} seconds';
<#else>
    -- Check a new command against committed state under the target writer's lock.
<#if field.referenceHistory>
    PERFORM pg_advisory_xact_lock_shared(hashtext('${field.referenceNamespace}.history'), hashtext(body ->> '${field.name}'));
    PERFORM 1 FROM ${field.referenceNamespace}.rehydrate(body ->> '${field.name}') AS target
    WHERE target.pending_command IS NULL AND target.payload IS NOT NULL<#if durable.tenancy??>
      AND target.payload ->> 'tenant' = body ->> 'tenant'</#if>;
<#else>
    PERFORM 1 FROM ${field.referenceNamespace}.aggregates AS target
    WHERE target.id = body ->> '${field.name}' AND target.pending_command IS NULL AND target.payload IS NOT NULL
<#if durable.tenancy??>
      AND target.payload ->> 'tenant' = body ->> 'tenant'
</#if>
    FOR SHARE;
</#if>
</#if>
    IF NOT FOUND THEN
        RETURN jsonb_build_object('id', object_id, 'version', 0, 'status', 'invalid');
    END IF;
</#if>
</#list>
<#if history>
    PERFORM restore_aggregate(object_id);
</#if>
    IF expected = 0 THEN
        INSERT INTO aggregates (id, version, payload, pending_command)
        VALUES (object_id, 1, body, request_id) ON CONFLICT DO NOTHING;
        inserted := FOUND;
    END IF;
    IF NOT inserted THEN
        SELECT * INTO current_row FROM aggregates WHERE id = object_id FOR UPDATE;
        IF current_row.pending_command IS NOT NULL THEN
            RETURN jsonb_build_object('id', object_id, 'version', current_row.version, 'status', 'pending');
        END IF;
        IF NOT FOUND OR current_row.version <> expected THEN
            RETURN jsonb_build_object('id', object_id, 'version', coalesce(current_row.version, 0), 'status', 'conflict');
        END IF;
        previous := current_row.payload;
        UPDATE aggregates SET version = expected + 1, payload = body, pending_command = request_id
        WHERE id = object_id;
    END IF;
    INSERT INTO sagas (command_id, aggregate_id, payload, previous_payload, version, status)
    VALUES (request_id, object_id, body, previous, expected + 1, 'pending');
    INSERT INTO outbox (command_id, aggregate_id, version, event_name, schema_version, payload)
    VALUES (request_id, object_id, expected + 1, '${durable.saved}', ${durable.version}, body),
           (request_id, object_id, expected + 1, '${durable.requested}', ${durable.version}, body);
    RETURN jsonb_build_object('id', object_id, 'version', expected + 1, 'status', 'accepted');
END
$body$;

-- The participant correlates its reply by command ID. The first terminal result wins.
CREATE OR REPLACE FUNCTION ${durable.namespace}.resolve(command_id text, success boolean) RETURNS jsonb
LANGUAGE plpgsql STRICT SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    instance sagas%ROWTYPE;
    terminal_version integer;
    terminal_payload jsonb;
<#if history && durable.snapshotFrequency??>
    terminal_event bigint;
</#if>
BEGIN
    SELECT * INTO instance FROM sagas s WHERE s.command_id = $1 FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF instance.status = 'pending' THEN
<#if history>
        -- Load the undo image from the same authoritative stream as the current state.
        instance.previous_payload := restore_aggregate(instance.aggregate_id);
</#if>
        instance.status := CASE WHEN success THEN 'completed' ELSE 'compensated' END;
        UPDATE aggregates
        SET pending_command = NULL, version = version + CASE WHEN success THEN 0 ELSE 1 END,
            payload = CASE WHEN success THEN payload ELSE instance.previous_payload END
        WHERE id = instance.aggregate_id AND pending_command = $1 AND version = instance.version
        RETURNING version, payload INTO STRICT terminal_version, terminal_payload;
        UPDATE sagas s SET status = instance.status, resolved_at = clock_timestamp()
        WHERE s.command_id = $1;
        INSERT INTO outbox (command_id, aggregate_id, version, event_name, schema_version, payload)
        VALUES ($1, instance.aggregate_id, terminal_version,
                CASE WHEN success THEN '${durable.completed}' ELSE '${durable.compensated}' END,
                ${durable.version}, terminal_payload)<#if history && durable.snapshotFrequency??>
        RETURNING event_id INTO terminal_event;
        -- A compensation can skip over the boundary. Check the distance instead of modulo.
        IF terminal_version::bigint >= ${durable.snapshotFrequency}::bigint + coalesce(
                (SELECT e.version FROM checkpoints c JOIN outbox e USING (event_id)
                 WHERE c.aggregate_id = instance.aggregate_id), 0) THEN
            INSERT INTO checkpoints (aggregate_id, event_id) VALUES (instance.aggregate_id, terminal_event)
            ON CONFLICT (aggregate_id) DO UPDATE SET event_id = excluded.event_id;
        END IF;<#else>;</#if>
    END IF;
    RETURN jsonb_build_object('id', instance.aggregate_id,
        'version', instance.version + CASE WHEN instance.status = 'completed' THEN 0 ELSE 1 END,
        'status', instance.status);
END
$body$;

-- Snapshots carry a per-aggregate version. A late event cannot undo a newer projection.
CREATE OR REPLACE FUNCTION ${durable.namespace}.project(event_id bigint) RETURNS boolean
LANGUAGE plpgsql STRICT SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    message outbox%ROWTYPE;
BEGIN
    PERFORM pg_advisory_xact_lock_shared(hashtext('${durable.namespace}.projection'), 0);
    SELECT * INTO message FROM outbox e WHERE e.event_id = $1;
    IF NOT FOUND THEN RETURN false; END IF;
    INSERT INTO inbox VALUES ($1) ON CONFLICT DO NOTHING;
    IF NOT FOUND THEN RETURN false; END IF;
    IF message.event_name IN ('${durable.saved}', '${durable.compensated}') THEN
        INSERT INTO projection (id, version, payload)
        VALUES (message.aggregate_id, message.version, message.payload)
        ON CONFLICT (id) DO UPDATE SET version = excluded.version, payload = excluded.payload
        WHERE projection.version < excluded.version;
    END IF;
    RETURN true;
END
$body$;

-- Block delivery during a rebuild. New outbox rows remain available for the next delivery.
CREATE OR REPLACE FUNCTION ${durable.namespace}.rebuild() RETURNS integer
LANGUAGE plpgsql SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    message_id bigint;
    receipts integer := 0;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('${durable.namespace}.projection'), 0);
    DELETE FROM inbox;
    DELETE FROM projection;
    FOR message_id IN SELECT event_id FROM outbox ORDER BY event_id LOOP
        PERFORM project(message_id);
        receipts := receipts + 1;
    END LOOP;
    RETURN receipts;
END
$body$;

-- An identity is not a commit offset. Always pick unseen rows, including late commits.
CREATE OR REPLACE FUNCTION ${durable.namespace}.project_batch(batch_size integer) RETURNS integer
LANGUAGE plpgsql SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $body$
DECLARE
    message_id bigint;
    receipts integer := 0;
BEGIN
    IF batch_size IS NULL OR batch_size NOT BETWEEN 1 AND 1000 THEN
        RAISE EXCEPTION 'Choose a batch size between 1 and 1000' USING ERRCODE = '22023';
    END IF;
    PERFORM pg_advisory_xact_lock_shared(hashtext('${durable.namespace}.projection'), 0);
    FOR message_id IN
        SELECT e.event_id FROM outbox e
        WHERE NOT EXISTS (SELECT FROM inbox i WHERE i.event_id = e.event_id)
        ORDER BY e.event_id LIMIT batch_size FOR UPDATE OF e SKIP LOCKED
    LOOP
        IF project(message_id) THEN receipts := receipts + 1; END IF;
    END LOOP;
    RETURN receipts;
END
$body$;
