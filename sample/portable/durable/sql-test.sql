-- Run with psql -X -v namespace=mx_demo -f sql-test.sql on an empty disposable installation.
-- The transaction rolls back every row. Identity counters, as in production, may have gaps.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL search_path = pg_catalog, :"namespace", pg_temp;
SET LOCAL plpgsql.check_asserts = on;

DO $test$
DECLARE
    signature text;
    first_command jsonb := '{"id":"one","commandId":"first","expectedVersion":0,"quantity":1,"label":"Coffee"}';
    second_command jsonb := '{"id":"one","commandId":"second","expectedVersion":1,"quantity":2,"label":"Tea"}';
BEGIN
    ASSERT NOT EXISTS (SELECT FROM aggregates) AND NOT EXISTS (SELECT FROM outbox), 'Use a new database';
    SELECT fingerprint INTO STRICT signature FROM contract;
    BEGIN
        PERFORM submit(first_command, NULL);
        RAISE EXCEPTION 'Missing fingerprint was accepted';
    EXCEPTION WHEN invalid_parameter_value THEN NULL;
    END;
    BEGIN
        PERFORM submit(first_command, signature || '0');
        RAISE EXCEPTION 'Incompatible fingerprint was accepted';
    EXCEPTION WHEN invalid_parameter_value THEN NULL;
    END;
    ASSERT submit(NULL, signature)->>'status' = 'invalid';
    ASSERT submit(first_command || '{"extra":1}', signature)->>'status' = 'invalid';
    ASSERT submit(first_command - 'commandId', signature)->>'status' = 'invalid';
    ASSERT submit(first_command || '{"expectedVersion":-1}', signature)->>'status' = 'invalid';
    ASSERT submit(first_command || '{"expectedVersion":2147483646}', signature)->>'status' = 'invalid';
    ASSERT submit(first_command || '{"expectedVersion":"0"}', signature)->>'status' = 'invalid';
    ASSERT submit(second_command, signature)->>'status' = 'conflict';
    ASSERT resolve('first', true) IS NULL;
    ASSERT NOT project(-1);
    ASSERT NOT EXISTS (SELECT FROM aggregates);
    ASSERT NOT EXISTS (SELECT FROM sagas);
    ASSERT NOT EXISTS (SELECT FROM inbox);
END
$test$;

-- The second event fails. There must be no partial aggregate, request or receipt.
SELECT events[2] AS reject_name FROM contract \gset
ALTER TABLE :"namespace".outbox ADD CONSTRAINT reject_request CHECK (event_name <> :'reject_name');
DO $test$
BEGIN
    BEGIN
        PERFORM submit('{"id":"one","commandId":"first","expectedVersion":0,"quantity":1,"label":"Coffee"}',
                       (SELECT fingerprint FROM contract));
        RAISE EXCEPTION 'Expected the request event to fail';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    ASSERT NOT EXISTS (SELECT FROM aggregates);
    ASSERT NOT EXISTS (SELECT FROM sagas);
    ASSERT NOT EXISTS (SELECT FROM outbox);
END
$test$;
ALTER TABLE :"namespace".outbox DROP CONSTRAINT reject_request;

DO $test$
DECLARE
    signature text;
    first_command jsonb := '{"id":"one","commandId":"first","expectedVersion":0,"quantity":1,"label":"Coffee"}';
    second_command jsonb := '{"id":"one","commandId":"second","expectedVersion":1,"quantity":2,"label":"Tea"}';
    receipt jsonb;
    terminal jsonb;
    latest bigint;
BEGIN
    SELECT fingerprint INTO STRICT signature FROM contract;
    receipt := submit(first_command, signature);
    ASSERT receipt = '{"id":"one","version":1,"status":"accepted"}'::jsonb;
    ASSERT submit(first_command, signature) = receipt;
    ASSERT submit(second_command, signature)->>'status' = 'pending';
    ASSERT submit(first_command || '{"quantity":2}', signature)->>'status' = 'conflict';
    ASSERT submit(first_command || '{"id":"two"}', signature)->>'status' = 'conflict';
    ASSERT (SELECT count(*) FROM outbox) = 2;
    ASSERT (SELECT count(*) FROM aggregates) = 1;
    ASSERT resolve('first', true) = '{"id":"one","version":1,"status":"completed"}'::jsonb;
    ASSERT resolve('first', false)->>'status' = 'completed';
    ASSERT submit(second_command, signature)->>'status' = 'accepted';
    terminal := resolve('second', false);
    ASSERT terminal = '{"id":"one","version":3,"status":"compensated"}'::jsonb;
    ASSERT resolve('second', true) = terminal;
    ASSERT submit(second_command, signature) = '{"id":"one","version":2,"status":"accepted"}'::jsonb;
    ASSERT (SELECT payload = first_command AND version = 3 AND pending_command IS NULL FROM aggregates WHERE id = 'one');
    ASSERT (SELECT count(*) FROM outbox) = 6;
    SELECT max(event_id) INTO latest FROM outbox;
    ASSERT project(latest);
    ASSERT NOT project(latest);
    ASSERT project((SELECT min(event_id) FROM outbox));
    ASSERT project_batch(1) = 1;
    ASSERT project_batch(1000) = 3;
    ASSERT project_batch(1) = 0;
    ASSERT (SELECT payload = first_command AND version = 3 FROM projection_live WHERE id = 'one');
    ASSERT rebuild() = 6;
    ASSERT rebuild() = 6;
    ASSERT (SELECT payload = first_command AND version = 3 FROM projection_live WHERE id = 'one');
    ASSERT NOT project(latest);
    BEGIN
        UPDATE outbox SET payload = NULL;
        RAISE EXCEPTION 'Event mutation succeeded' USING ERRCODE = 'P0004';
    EXCEPTION WHEN raise_exception THEN NULL;
    END;
    ASSERT submit(first_command || '{"id":"two","commandId":"third"}', signature)->>'status' = 'accepted';
    ASSERT resolve('third', false)->>'status' = 'compensated';
    ASSERT rebuild() = 9;
    ASSERT NOT EXISTS (SELECT FROM projection_live WHERE id = 'two');
    ASSERT (SELECT version = 2 AND payload IS NULL FROM projection WHERE id = 'two');
    ASSERT submit(first_command || '{"id":"two","commandId":"fourth"}', signature)->>'status' = 'conflict';
    ASSERT submit(first_command || '{"id":"two","commandId":"fourth","expectedVersion":2}', signature)->>'status' = 'accepted';
END
$test$;
ROLLBACK;
