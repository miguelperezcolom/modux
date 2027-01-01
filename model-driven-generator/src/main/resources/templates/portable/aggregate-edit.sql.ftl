-- An edit consumes the same key space as a full command. Preserve the request
-- separately so that retry identity cannot depend on the resulting document.
CREATE TABLE IF NOT EXISTS ${durable.namespace}.child_edits (
    command_id text PRIMARY KEY REFERENCES ${durable.namespace}.sagas,
    edit_document jsonb NOT NULL
);

-- The service first obtains the exact candidate for native rules. This read
-- creates no reservation. The commit call repeats it and checks the candidate.
CREATE OR REPLACE FUNCTION ${durable.namespace}.prepare_edit(wire text, fingerprint text) RETURNS jsonb
LANGUAGE plpgsql SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $edit$
DECLARE
    request jsonb;
    object_id text;
    request_id text;
    revision integer;
    waiting text;
    body jsonb;
    invalid jsonb;
    prior sagas%ROWTYPE;
    change jsonb;
    action text;
    child_id text;
    delta jsonb;
    segment text;
    keys text[];
    node jsonb;
    position_index integer;
    touched jsonb := '[]'::jsonb;
    target jsonb;
BEGIN
    IF $2 IS DISTINCT FROM '${durable.contract}' OR NOT EXISTS (
        SELECT FROM contract c WHERE c.fingerprint = $2
    ) THEN
        RAISE EXCEPTION 'Portable contract does not match the deployed service' USING ERRCODE = '22023';
    END IF;
    IF wire IS NULL OR NOT pg_input_is_valid(wire, 'jsonb') THEN
        RETURN '{"bad":true}'::jsonb;
    END IF;
    request := wire::jsonb;
    object_id := request ->> 'id';
    request_id := request ->> 'commandId';
    IF jsonb_typeof(request) IS DISTINCT FROM 'object'
       OR jsonb_typeof(request -> 'id') IS DISTINCT FROM 'string' THEN
        RETURN '{"bad":true}'::jsonb;
    END IF;
    invalid := jsonb_build_object('receipt', jsonb_build_object('id', object_id, 'version', 0, 'status', 'invalid'));
    IF request - ARRAY['id','commandId','expectedVersion','changes','edits'<#if durable.tenancy??>,'tenant'</#if>]::text[] <> '{}'::jsonb
<#if durable.tenancy??>
       OR request ->> 'tenant' IS DISTINCT FROM ('tenant:' || current_database())
</#if>
       OR length(object_id) > 256 OR object_id !~ '[^[:space:]]'
       OR jsonb_typeof(request -> 'commandId') IS DISTINCT FROM 'string'
       OR length(request_id) > 256 OR request_id !~ '[^[:space:]]'
       OR jsonb_typeof(request -> 'expectedVersion') IS DISTINCT FROM 'number'
       OR (request ->> 'expectedVersion') !~ '^[1-9][0-9]{0,9}$'
       OR (request -> 'expectedVersion') > '2147483645'::jsonb
       OR jsonb_typeof(request -> 'edits') IS DISTINCT FROM 'array' THEN
        RETURN invalid;
    END IF;
    IF jsonb_array_length(request -> 'edits') NOT BETWEEN 1 AND 100 THEN RETURN invalid; END IF;

    PERFORM pg_advisory_xact_lock(hashtext('${durable.namespace}.submit'), hashtext(request_id));
    SELECT * INTO prior FROM sagas WHERE command_id = request_id;
    IF FOUND THEN
        IF EXISTS (SELECT FROM child_edits e WHERE e.command_id = request_id AND e.edit_document = request) THEN
            RETURN jsonb_build_object('receipt', jsonb_build_object('id', object_id, 'version', prior.version, 'status', 'accepted'));
        END IF;
        RETURN jsonb_build_object('receipt', jsonb_build_object('id', object_id, 'version', 0, 'status', 'conflict'));
    END IF;
    SELECT a.version, a.pending_command, a.payload INTO revision, waiting, body
<#if history>
    FROM rehydrate(object_id) a;
<#else>
    FROM aggregates a WHERE a.id = object_id;
</#if>
    IF waiting IS NOT NULL THEN
        RETURN jsonb_build_object('receipt', jsonb_build_object('id', object_id, 'version', revision, 'status', 'pending'));
    END IF;
    IF body IS NULL OR revision IS DISTINCT FROM (request ->> 'expectedVersion')::integer THEN
        RETURN jsonb_build_object('receipt', jsonb_build_object('id', object_id, 'version', coalesce(revision, 0), 'status', 'conflict'));
    END IF;

    -- Coupled root scalars, e.g. a line total, can change in the same version.
    IF request ? 'changes' THEN
        delta := request -> 'changes';
        IF jsonb_typeof(delta) <> 'object' OR delta = '{}'::jsonb THEN RETURN invalid; END IF;
        IF EXISTS (SELECT FROM jsonb_each(delta) d(k,v) WHERE d.k IN ('id','commandId','expectedVersion','tenant')
                   OR jsonb_typeof(d.v) NOT IN ('string','number','boolean')
                   OR jsonb_typeof(body -> d.k) IS DISTINCT FROM jsonb_typeof(d.v)) THEN RETURN invalid; END IF;
        body := body || delta;
    END IF;
    body := body || jsonb_build_object('commandId', request_id, 'expectedVersion', revision);
    FOR change IN SELECT value FROM jsonb_array_elements(request -> 'edits') LOOP
        IF jsonb_typeof(change) <> 'object' THEN RETURN invalid; END IF;
        action := change ->> 'op';
        child_id := change ->> 'id';
        delta := change -> 'values';
        IF change - ARRAY['op','path','id','values']::text[] <> '{}'::jsonb
           OR jsonb_typeof(change -> 'op') IS DISTINCT FROM 'string' OR action NOT IN ('add','update','remove')
           OR jsonb_typeof(change -> 'id') IS DISTINCT FROM 'string' OR length(child_id) > 256
           OR child_id !~ '[^[:space:]]' OR jsonb_typeof(change -> 'path') IS DISTINCT FROM 'array'
           OR (action = 'remove' AND delta IS NOT NULL)
           OR (action <> 'remove' AND (jsonb_typeof(delta) IS DISTINCT FROM 'object' OR delta ? 'id'))
           OR (action = 'update' AND (delta = '{}'::jsonb OR jsonb_path_exists(delta, 'strict $.** ? (@.type() == "array")'))) THEN
            RETURN invalid;
        END IF;
        IF jsonb_array_length(change -> 'path') NOT BETWEEN 1 AND 16
           OR EXISTS (SELECT FROM jsonb_array_elements(change -> 'path') p(v)
                      WHERE jsonb_typeof(p.v) <> 'string' OR length(p.v #>> '{}') NOT BETWEEN 1 AND 256) THEN
            RETURN invalid;
        END IF;
        -- Reject duplicate and ancestor/descendant targets even when indexes shift.
        target := (change -> 'path') || jsonb_build_array(child_id);
        IF EXISTS (
            SELECT FROM jsonb_array_elements(touched) prev(route)
            WHERE NOT EXISTS (
                SELECT FROM generate_series(0, least(jsonb_array_length(prev.route), jsonb_array_length(target)) - 1) i
                WHERE prev.route -> i IS DISTINCT FROM target -> i
            )
        ) THEN RETURN invalid; END IF;
        touched := touched || jsonb_build_array(target);

        -- Only object fields and stable child IDs can select a branch. Array
        -- positions are computed inside this call and never supplied by a caller.
        keys := ARRAY[]::text[];
        node := body;
        FOR segment IN SELECT value FROM jsonb_array_elements_text(change -> 'path') LOOP
            IF jsonb_typeof(node) = 'array' THEN
                SELECT ord::integer - 1 INTO position_index FROM jsonb_array_elements(node) WITH ORDINALITY AS item(v,ord)
                WHERE (item.v ->> 'id') COLLATE "C" = segment;
                IF position_index IS NULL THEN RETURN invalid; END IF;
                keys := array_append(keys, position_index::text);
                node := node -> position_index;
            ELSIF jsonb_typeof(node) = 'object' THEN
                keys := array_append(keys, segment);
                node := node -> segment;
            ELSE RETURN invalid;
            END IF;
        END LOOP;
        IF jsonb_typeof(node) IS DISTINCT FROM 'array' THEN RETURN invalid; END IF;
        SELECT ord::integer - 1 INTO position_index FROM jsonb_array_elements(node) WITH ORDINALITY AS item(v,ord)
        WHERE (item.v ->> 'id') COLLATE "C" = child_id;
        IF action = 'add' THEN
            IF position_index IS NOT NULL THEN RETURN invalid; END IF;
            node := node || jsonb_build_array(delta || jsonb_build_object('id', child_id));
        ELSIF position_index IS NULL THEN RETURN invalid;
        ELSIF action = 'remove' THEN
            node := node - position_index;
        ELSE
            node := jsonb_set(node, ARRAY[position_index::text], (node -> position_index) || delta, false);
        END IF;
        body := jsonb_set(body, keys, node, false);
    END LOOP;
    IF false
<#include "aggregate-input.sql.ftl">
    THEN RETURN invalid; END IF;
    RETURN jsonb_build_object('candidate', body);
END
$edit$;

CREATE OR REPLACE FUNCTION ${durable.namespace}.submit_edit(wire text, fingerprint text, candidate jsonb, decision integer)
RETURNS jsonb LANGUAGE plpgsql SET search_path = pg_catalog, ${durable.namespace}, pg_temp AS $edit$
DECLARE
    prepared jsonb := prepare_edit(wire, fingerprint);
    receipt jsonb;
BEGIN
    -- The advisory lock taken in prepare_edit is held to transaction end.
    IF prepared ? 'receipt' THEN RETURN prepared -> 'receipt'; END IF;
    IF NOT (prepared ? 'candidate') OR prepared -> 'candidate' IS DISTINCT FROM candidate THEN
        RAISE EXCEPTION 'Changed edit candidate' USING ERRCODE = '22023';
    END IF;
    IF decision IS DISTINCT FROM 200 THEN RETURN NULL; END IF;
    receipt := submit<#if ops[0].rule!false>_checked</#if>(candidate, fingerprint<#if ops[0].rule!false>, decision</#if>);
    IF receipt ->> 'status' = 'accepted' THEN
        INSERT INTO child_edits(command_id, edit_document) VALUES (candidate ->> 'commandId', wire::jsonb);
    END IF;
    RETURN receipt;
END
$edit$;
