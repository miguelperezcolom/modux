"""Publish one complete, committed observation of a generated source. Requires Python 3 and psycopg 3."""
import argparse
import os
import sys

import psycopg
from psycopg import sql

SOURCES = {
<#list referenceSources as schema, contract>
    "${schema}": "${contract}",
</#list>
}
RECEIVER = "${durable.namespace}"
CONTRACT = "${durable.contract}"
ISOLATED = <#if durable.tenancy??>True<#else>False</#if>


def verify(db, namespace, expected):
    row = db.execute(sql.SQL("SELECT current_database(), fingerprint FROM {}.contract WHERE singleton")
                     .format(sql.Identifier(namespace))).fetchone()
    if not row or row[1] != expected:
        raise ValueError("Unexpected deployment")
    return row[0]


def snapshot(db, origin, receiver_name):
    # A read-only repeatable snapshot includes late commits on the next pass regardless of event IDs.
    db.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY")
    if db.execute("SELECT pg_is_in_recovery()").fetchone()[0]:
        raise ValueError("Expected the publishing primary")
    source_name = verify(db, origin, SOURCES[origin])
    if ISOLATED and source_name != receiver_name:
        raise ValueError("Incompatible deployments")
    with db.cursor(name="reference_snapshot") as reader:
        reader.execute(sql.SQL("SELECT aggregate_id, version, terminal, live, scope_matches FROM {}.reference_feed")
                       .format(sql.Identifier(origin)))
        for key, version, terminal, live, scope_matches in reader:
            if scope_matches is not True:
                raise ValueError("Unexpected source scope")
            yield key, version, terminal, live


def refresh(origin, source_dsn, receiver_dsn):
    if origin not in SOURCES or not source_dsn.strip() or not receiver_dsn.strip():
        raise ValueError("Invalid reference configuration")
    options = dict(connect_timeout=5, options="-c statement_timeout=60000 -c lock_timeout=5000")
    with psycopg.connect(receiver_dsn, **options) as local:
        receiver_name = verify(local, RECEIVER, CONTRACT)
        local.execute("SET LOCAL search_path = pg_catalog, ${durable.namespace}, pg_temp")
        local.execute("SELECT pg_advisory_xact_lock(hashtext(%s), hashtext(%s))",
                      (RECEIVER + ".references", origin))
        # Measure age on the receiver before opening a source snapshot. Slow copies cannot extend it.
        observed = local.execute("SELECT clock_timestamp()").fetchone()[0]
        local.execute("""CREATE TEMP TABLE incoming_references (
            aggregate_id text PRIMARY KEY, version integer NOT NULL,
            terminal boolean NOT NULL, live boolean NOT NULL
        ) ON COMMIT DROP""")
        with psycopg.connect(source_dsn, **options) as source, local.cursor() as cursor:
            with cursor.copy("COPY pg_temp.incoming_references FROM STDIN") as copy:
                for row in snapshot(source, origin, receiver_name):
                    copy.write_row(row)

        # A restore or incomplete snapshot must not revalidate a previously seen key or erase a tombstone.
        regressed = local.execute("""
            SELECT 1 FROM reference_state old LEFT JOIN pg_temp.incoming_references i USING (aggregate_id)
            WHERE old.origin = %s AND (i.aggregate_id IS NULL
                OR (i.version, i.terminal) < (old.version, old.terminal)
                OR ((i.version, i.terminal) = (old.version, old.terminal) AND i.live <> old.live))
            LIMIT 1
        """, (origin,)).fetchone()
        if regressed:
            raise ValueError("Source continuity changed")
        published = local.execute("""
            INSERT INTO reference_refresh AS r (origin, receiver, observed_at)
            VALUES (%s, current_database(), %s)
            ON CONFLICT (origin) DO UPDATE SET observed_at = excluded.observed_at
            WHERE r.receiver = current_database() AND r.observed_at <= excluded.observed_at
        """, (origin, observed))
        if published.rowcount != 1:
            raise ValueError("Receiver continuity changed")
        return local.execute("""
            INSERT INTO reference_state AS r (origin, aggregate_id, version, terminal, live)
            SELECT %s, aggregate_id, version, terminal, live FROM pg_temp.incoming_references
            ON CONFLICT (origin, aggregate_id) DO UPDATE
            SET version = excluded.version, terminal = excluded.terminal, live = excluded.live
            WHERE (r.version, r.terminal) < (excluded.version, excluded.terminal)
        """, (origin,)).rowcount


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origin", choices=sorted(SOURCES))
    args = parser.parse_args()
    try:
        changed = refresh(args.origin, os.environ["SOURCE_DSN"], os.environ["RECEIVER_DSN"])
    except (KeyError, ValueError, psycopg.Error):
        print("Reference refresh failed. Check connectivity, grants, contract, tenant and continuity.", file=sys.stderr)
        sys.exit(1)
    print(f"Published {args.origin} observation. Changed keys = {changed}")
