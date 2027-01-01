<#if publishReferences??>
-- Grant the remote worker SELECT on this view and contract only. No business payload leaves the source.
CREATE OR REPLACE VIEW ${durable.namespace}.reference_feed AS
SELECT DISTINCT ON (aggregate_id) aggregate_id, version,
       event_name <> '${durable.saved}' AS terminal,
       event_name <> '${durable.saved}' AND payload IS NOT NULL AS live,
<#if durable.tenancy??>
       CASE WHEN payload IS NULL THEN event_name = '${durable.compensated}'
            ELSE payload ->> 'tenant' = 'tenant:' || current_database() END AS scope_matches
<#else>
       true AS scope_matches
</#if>
FROM ${durable.namespace}.outbox
WHERE event_name IN ('${durable.saved}', '${durable.completed}', '${durable.compensated}')
ORDER BY aggregate_id, version DESC, (event_name <> '${durable.saved}') DESC;
</#if>
<#if referenceSources??>
-- A heartbeat advances only in the same transaction as a complete refresh for this source.
CREATE TABLE IF NOT EXISTS ${durable.namespace}.reference_refresh (
    origin text PRIMARY KEY,
    receiver text NOT NULL,
    observed_at timestamptz NOT NULL
);
CREATE TABLE IF NOT EXISTS ${durable.namespace}.reference_state (
    origin text NOT NULL REFERENCES ${durable.namespace}.reference_refresh,
    aggregate_id text NOT NULL,
    version integer NOT NULL CHECK (version > 0),
    terminal boolean NOT NULL,
    live boolean NOT NULL CHECK (terminal OR NOT live),
    PRIMARY KEY (origin, aggregate_id)
);
</#if>
