CREATE TABLE IF NOT EXISTS hub_schema(singleton BOOLEAN PRIMARY KEY CHECK(singleton), version INTEGER NOT NULL);
INSERT INTO hub_schema VALUES(true, 1) ON CONFLICT DO NOTHING;
DO $$
BEGIN
  IF (SELECT version FROM hub_schema WHERE singleton) <> 1 THEN
    RAISE EXCEPTION 'Unsupported Hub schema version';
  END IF;
END $$;
CREATE TABLE IF NOT EXISTS events(rowid BIGSERIAL,tenant TEXT,id TEXT,attempt INTEGER,integrationId TEXT,occurredAt TEXT COLLATE "C",data JSON,PRIMARY KEY(tenant,id,attempt));
CREATE TABLE IF NOT EXISTS event_fingerprints(tenant TEXT,id TEXT,attempt INTEGER,digest TEXT NOT NULL,PRIMARY KEY(tenant,id,attempt));
CREATE TABLE IF NOT EXISTS retention_runs(tenant TEXT,id TEXT,at TEXT,cutoff TEXT,attempts INTEGER,PRIMARY KEY(tenant,id));
CREATE INDEX IF NOT EXISTS event_history ON events(tenant,id,occurredAt);
CREATE INDEX IF NOT EXISTS recent ON events(tenant,occurredAt);
CREATE INDEX IF NOT EXISTS by_gateway ON events(tenant,integrationId,occurredAt);
CREATE TABLE IF NOT EXISTS latest(tenant TEXT,id TEXT,integrationId TEXT,status TEXT,errorCode TEXT,data JSON,PRIMARY KEY(tenant,id));
CREATE INDEX IF NOT EXISTS unresolved ON latest(tenant,integrationId,status,errorCode);
CREATE INDEX IF NOT EXISTS active_faults ON latest(tenant,integrationId,errorCode) WHERE errorCode!='';
CREATE TABLE IF NOT EXISTS incidents(tenant TEXT,id TEXT,integrationId TEXT,errorCode TEXT,status TEXT,assignee TEXT,openedAt TEXT,PRIMARY KEY(tenant,id));
CREATE UNIQUE INDEX IF NOT EXISTS open_issue ON incidents(tenant,integrationId,errorCode) WHERE status!='resolved';
CREATE TABLE IF NOT EXISTS controls(tenant TEXT,id TEXT,paused INTEGER,PRIMARY KEY(tenant,id));
CREATE TABLE IF NOT EXISTS actions(tenant TEXT,id TEXT,integrationId TEXT,type TEXT,resourceId TEXT,attempt INTEGER,status TEXT,actor TEXT,approver TEXT,createdAt TEXT,requestKey TEXT,lease TEXT DEFAULT '',expires BIGINT DEFAULT 0,receipt TEXT DEFAULT '',PRIMARY KEY(tenant,id),UNIQUE(tenant,actor,requestKey));
CREATE INDEX IF NOT EXISTS active_retries ON actions(tenant,resourceId) WHERE type='retry' AND status IN ('requested','approved','running');
CREATE TABLE IF NOT EXISTS recovery(tenant TEXT,integrationId TEXT,operation TEXT,watermark TEXT COLLATE "C",PRIMARY KEY(tenant,integrationId,operation));
CREATE TABLE IF NOT EXISTS audit(seq BIGSERIAL PRIMARY KEY,tenant TEXT,actionId TEXT,status TEXT,actor TEXT,at TEXT);
