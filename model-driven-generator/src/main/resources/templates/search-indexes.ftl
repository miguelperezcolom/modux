-- The indexes of the text searches (GENERATED — reapplied when a search changes, rebuilding them).
-- Only Postgres reads this folder. Each one repeats, word for word, what its query asks for.
<#list searches as s>

DROP INDEX IF EXISTS ${s.index};
CREATE INDEX ${s.index} ON ${s.table} USING gin ((${s.document}));
</#list>
