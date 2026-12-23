package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity.ChangeCapture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What Kafka Connect needs to capture the changes of some tables of an external system (Debezium):
 * one topic per table, each message the row as it is now, or as it was with {@code __deleted}.
 * Where the database is and who reads it come from the environment of Kafka Connect.
 */
final class ChangeCaptureConnector {

    private ChangeCaptureConnector() {
    }

    static String slug(String name) {
        return name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    /** The topic with the changes of a table: the same whatever the database puts in the way (schema, case). */
    static String topic(String system, ExternalSystemTableEntity table) {
        return "cdc." + slug(system) + "." + slug(table.name());
    }

    static String name(String system, ChangeCapture engine) {
        return slug(system) + "-" + engine.name().toLowerCase();
    }

    /** {@code ERP_DB_HOST, _PORT, _NAME, _USER, _PASSWORD}. */
    static List<String> environment(String prefix) {
        return List.of(prefix + "_DB_HOST", prefix + "_DB_PORT", prefix + "_DB_NAME", prefix + "_DB_USER", prefix + "_DB_PASSWORD");
    }

    static Map<String, Object> config(String system, String prefix, ChangeCapture engine, List<ExternalSystemTableEntity> tables) {
        var name = name(system, engine);
        var c = new LinkedHashMap<String, Object>();
        c.put("connector.class", switch (engine) {
            case POSTGRES -> "io.debezium.connector.postgresql.PostgresConnector";
            case MYSQL -> "io.debezium.connector.mysql.MySqlConnector";
            case MARIADB -> "io.debezium.connector.mariadb.MariaDbConnector";
            case SQLSERVER -> "io.debezium.connector.sqlserver.SqlServerConnector";
            case ORACLE -> "io.debezium.connector.oracle.OracleConnector";
        });
        c.put("tasks.max", "1");
        c.put("topic.prefix", "cdc." + name);
        c.put("database.hostname", env(prefix, "HOST"));
        c.put("database.port", env(prefix, "PORT"));
        c.put("database.user", env(prefix, "USER"));
        c.put("database.password", env(prefix, "PASSWORD"));
        switch (engine) {
            case POSTGRES -> {
                c.put("database.dbname", env(prefix, "NAME"));
                c.put("plugin.name", "pgoutput");
                c.put("slot.name", "modux_" + name.replace('-', '_'));
                c.put("publication.name", "modux_" + name.replace('-', '_'));
                c.put("publication.autocreate.mode", "filtered");
            }
            case MYSQL, MARIADB -> {
                c.put("database.include.list", env(prefix, "NAME"));
                // unique among the replicas of that database
                c.put("database.server.id", String.valueOf(100_000 + Math.floorMod(name.hashCode(), 800_000)));
            }
            case SQLSERVER -> {
                c.put("database.names", env(prefix, "NAME"));
                c.put("database.encrypt", "false");
            }
            case ORACLE -> c.put("database.dbname", env(prefix, "NAME"));
        }
        if (engine != ChangeCapture.POSTGRES) {
            c.put("schema.history.internal.kafka.bootstrap.servers", "${env:BOOTSTRAP_SERVERS}");
            c.put("schema.history.internal.kafka.topic", "cdc." + name + ".schema-history");
        }
        c.put("table.include.list", String.join(",", tables.stream().map(t -> "(.*\\.)?" + t.name().replace(".", "\\.").replace("$", "\\$")).toList()));
        // the first time, the rows that are already there
        c.put("snapshot.mode", "initial");
        c.put("decimal.handling.mode", "string");
        c.put("time.precision.mode", "connect");
        c.put("key.converter", "org.apache.kafka.connect.json.JsonConverter");
        c.put("key.converter.schemas.enable", "false");
        c.put("value.converter", "org.apache.kafka.connect.json.JsonConverter");
        c.put("value.converter.schemas.enable", "false");
        var steps = new java.util.ArrayList<String>(List.of("row"));
        c.put("transforms.row.type", "io.debezium.transforms.ExtractNewRecordState");
        c.put("transforms.row.delete.tombstone.handling.mode", "rewrite");
        // __op: «r» for what was already there the first time; __source_ts_ms: when it happened in its database
        c.put("transforms.row.add.fields", "op,source.ts_ms");
        for (int i = 0; i < tables.size(); i++) {
            var step = "topic" + (i + 1);
            steps.add(step);
            c.put("transforms." + step + ".type", "org.apache.kafka.connect.transforms.RegexRouter");
            c.put("transforms." + step + ".regex", "(?i)cdc\\." + name.replace("-", "\\-") + "\\.(.*\\.)?" + tables.get(i).name().replace(".", "\\.").replace("$", "\\$"));
            c.put("transforms." + step + ".replacement", topic(system, tables.get(i)));
        }
        c.put("transforms", String.join(",", steps));
        return c;
    }

    private static String env(String prefix, String what) {
        return "${env:" + prefix + "_DB_" + what + "}";
    }
}
