package io.mateu.modux.modeldrivengenerator.application.usecases.project.importdatabase;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelFieldValidationType;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.ExternalSystemDirection;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.ExternalSystemProtocol;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Reads the tables of a database that already exists: its system becomes an external system, each
 * table one of its tables, and what a row of it is a model. From there they are read, captured and
 * translated like any other. Only the structure is read, never a row.
 *
 * <p>Ids are deterministic, so reading it again brings what changed. What was added by hand (a
 * description, how changes are captured, the fields that say what happened to a row) stays.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ImportDatabaseUseCase {

    final ModelStore repository;

    private record Column(String name, FieldDataType type, boolean required, String remarks) {
    }

    private record Table(String schema, String name, String remarks, List<Column> columns, List<String> key,
                         Map<String, String> references) {
    }

    public void handle(ImportDatabaseCommand command) {
        if (command.system() == null || kebab(command.system()).isEmpty()) {
            throw new IllegalArgumentException("Say which system the database belongs to");
        }
        // everything is read before anything is written
        var tables = read(command);
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No tables to import"
                    + (command.schema() == null ? "" : " in the schema '" + command.schema() + "'")
                    + (command.tables() == null ? "" : " with a name like '" + command.tables() + "'")
                    + ": check the schema, the names and what the user may see");
        }
        var system = repository.findAllOfType(ExternalSystemEntity.class).stream()
                .filter(s -> kebab(command.system()).equals(kebab(String.valueOf(s.name()))) || command.system().equals(s.id()))
                .findFirst()
                .orElseGet(() -> ExternalSystemEntity.builder().id("ext-" + kebab(command.system())).name(command.system())
                        .protocol(ExternalSystemProtocol.DATABASE).direction(ExternalSystemDirection.INBOUND).build());
        var known = new ArrayList<>(system.tables());
        for (var table : tables) {
            var at = indexOf(known, table);
            var old = at < 0 ? null : known.get(at);
            var slug = kebab(system.name()) + "-" + kebab(table.name());
            var modelId = old != null && old.modelId() != null ? old.modelId() : "model-" + slug;
            repository.save(model(modelId, system, table));
            var updated = new ExternalSystemTableEntity(old == null ? "tbl-" + slug : old.id(),
                    old == null ? qualified(command, table) : old.name(),
                    old != null && old.description() != null ? old.description() : describe(table),
                    old == null ? null : old.changeCapture(), modelId);
            if (at < 0) {
                known.add(updated);
            } else {
                known.set(at, updated);
            }
            log.info("Table '{}': {} columns", table.name(), table.columns().size());
        }
        repository.save(system.withTables(known));
        log.info("{} tables of '{}' in the model", tables.size(), system.name());
    }

    private ModelEntity model(String id, ExternalSystemEntity system, Table table) {
        var existing = repository.findById(id, ModelEntity.class);
        var before = existing.map(ModelEntity::fields).orElse(List.of());
        var fields = new ArrayList<ModelFieldEntity>();
        var names = new LinkedHashMap<String, String>();
        for (var column : table.columns()) {
            var twin = names.putIfAbsent(plain(column.name()), column.name());
            if (twin != null) {
                log.warn("Table '{}': the columns '{}' and '{}' are read as the same field; only the first is in the model",
                        table.name(), twin, column.name());
                continue;
            }
            var old = before.stream().filter(f -> f.systemValue() == null && plain(f.name()).equals(plain(column.name()))).findFirst();
            // what somebody called it by hand is theirs
            fields.add(old.map(f -> isLabel(column) && (f.label() == null || f.label().isBlank()) ? labelled(f, column.remarks()) : f)
                    .orElseGet(() -> field(id, column)));
        }
        for (var field : before) {
            if (field.systemValue() != null) {
                fields.add(field);
            } else if (!names.containsKey(plain(field.name()))) {
                log.warn("Table '{}' no longer has the column of '{}': it leaves the model; check what translated it",
                        table.name(), field.name());
            }
        }
        return new ModelEntity(id, existing.map(ModelEntity::name).orElse(pascal(table.name()) + "Of" + pascal(system.name())),
                fields, existing.map(ModelEntity::validations).orElse(List.of()),
                existing.map(ModelEntity::projectId).orElse(null),
                existing.map(ModelEntity::mixinModelIds).orElse(null));
    }

    private static ModelFieldEntity field(String modelId, Column column) {
        var id = modelId + "-" + kebab(column.name());
        var field = new ModelFieldEntity(id, fieldName(column.name()), true, column.type(), null, false, null,
                column.required() ? List.of(new ModelFieldValidationEntity(id + "-required", ModelFieldValidationType.NotNull, null)) : List.of());
        return isLabel(column) ? labelled(field, column.remarks()) : field;
    }

    /** Whether what the database says of a column is short enough to be what it is called; if not, the table tells it. */
    private static boolean isLabel(Column column) {
        return column.remarks() != null && column.remarks().length() <= 40;
    }

    private static ModelFieldEntity labelled(ModelFieldEntity f, String label) {
        return new ModelFieldEntity(f.id(), f.name(), f.basicType(), f.type(), f.modelId(), f.isEnum(), f.enumId(), f.validations(),
                f.piiClassification(), f.anonymizationStrategy(), label, f.priority(), f.identifier(), f.valueObjectId(), f.entityId(),
                f.collection(), f.stereotype(), f.readOnly(), f.systemValue(), f.referenceAggregateId(), f.currencyField(), f.contentTypeId(),
                f.visibleWhen(), f.requiredWhen(), f.computed(), f.numbering(), f.referenceMaxAgeSeconds());
    }

    // ---- the database --------------------------------------------------------------------

    private static List<Table> read(ImportDatabaseCommand command) {
        var wanted = command.tables() == null ? null : Pattern.compile(command.tables(), Pattern.CASE_INSENSITIVE);
        var credentials = new Properties();
        if (command.user() != null) {
            credentials.setProperty("user", command.user());
        }
        if (command.password() != null) {
            credentials.setProperty("password", command.password());
        }
        try (var connection = DriverManager.getConnection(command.url(), credentials)) {
            connection.setReadOnly(true);
            var meta = connection.getMetaData();
            // MySQL and MariaDB call a schema a catalog
            var catalogs = !meta.supportsSchemasInTableDefinitions();
            var catalog = catalogs && command.schema() != null ? command.schema() : connection.getCatalog();
            var schema = catalogs ? null : schema(connection, meta, command.schema());
            var tables = new ArrayList<Table>();
            try (var rows = meta.getTables(catalog, literal(meta, schema), "%", null)) {
                while (rows.next()) {
                    var type = String.valueOf(rows.getString("TABLE_TYPE")).toUpperCase(Locale.ROOT);
                    var name = rows.getString("TABLE_NAME");
                    if ((type.equals("TABLE") || type.equals("BASE TABLE") || type.equals("PARTITIONED TABLE"))
                            && (wanted == null || wanted.matcher(name).matches())) {
                        tables.add(new Table(catalogs ? catalog : rows.getString("TABLE_SCHEM"), name, rows.getString("REMARKS"),
                                new ArrayList<>(), new ArrayList<>(), new LinkedHashMap<>()));
                    }
                }
            }
            for (var table : tables) {
                var in = catalogs ? null : table.schema();
                try (var rows = meta.getColumns(catalog, literal(meta, in), literal(meta, table.name()), "%")) {
                    while (rows.next()) {
                        table.columns().add(new Column(rows.getString("COLUMN_NAME"), type(rows),
                                rows.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls, words(rows.getString("REMARKS"), "")));
                    }
                }
                try (var rows = meta.getPrimaryKeys(catalog, in, table.name())) {
                    var key = new java.util.TreeMap<Integer, String>();
                    while (rows.next()) {
                        key.put(rows.getInt("KEY_SEQ"), rows.getString("COLUMN_NAME"));
                    }
                    table.key().addAll(key.values());
                }
                try (var rows = meta.getImportedKeys(catalog, in, table.name())) {
                    while (rows.next()) {
                        table.references().put(rows.getString("FKCOLUMN_NAME"), rows.getString("PKTABLE_NAME"));
                    }
                }
            }
            return tables;
        } catch (SQLException e) {
            var noDriver = "08001".equals(e.getSQLState()) && String.valueOf(e.getMessage()).startsWith("No suitable driver");
            throw new IllegalArgumentException(noDriver
                    ? "No driver for that database: add it to the plugin's <dependencies> (PostgreSQL and H2 come with it)"
                    : "The database could not be read: " + e.getMessage(), e);
        }
    }

    /** The schema as the database writes it: some keep the names in upper case. */
    private static String schema(Connection connection, DatabaseMetaData meta, String asked) throws SQLException {
        if (asked == null) {
            return connection.getSchema();
        }
        try (var rows = meta.getSchemas()) {
            String similar = null;
            while (rows.next()) {
                var name = rows.getString("TABLE_SCHEM");
                if (name.equals(asked)) {
                    return name;
                }
                similar = name.equalsIgnoreCase(asked) ? name : similar;
            }
            return similar != null ? similar : asked;
        }
    }

    /** The name as itself where the driver takes a pattern: an underscore stands there for any letter. */
    private static String literal(DatabaseMetaData meta, String name) throws SQLException {
        var escape = meta.getSearchStringEscape();
        return name == null || escape == null || escape.isEmpty() ? name
                : name.replace(escape, escape + escape).replace("_", escape + "_").replace("%", escape + "%");
    }

    private static FieldDataType type(ResultSet column) throws SQLException {
        var name = String.valueOf(column.getString("TYPE_NAME")).toLowerCase(Locale.ROOT);
        if (name.contains("money")) {
            return FieldDataType.money;
        }
        return switch (column.getInt("DATA_TYPE")) {
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER -> FieldDataType.integer;
            // a long does not fit in the model's integer
            case Types.BIGINT, Types.FLOAT, Types.REAL, Types.DOUBLE -> FieldDataType.number;
            case Types.NUMERIC, Types.DECIMAL -> column.getInt("DECIMAL_DIGITS") == 0 && column.getInt("COLUMN_SIZE") > 0 && column.getInt("COLUMN_SIZE") < 10
                    ? FieldDataType.integer : FieldDataType.number;
            case Types.BIT, Types.BOOLEAN -> column.getInt("COLUMN_SIZE") > 1 && name.startsWith("bit") ? FieldDataType.string : FieldDataType.bool;
            case Types.DATE -> FieldDataType.date;
            case Types.TIME, Types.TIME_WITH_TIMEZONE -> FieldDataType.time;
            case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> FieldDataType.dateTime;
            default -> FieldDataType.string;
        };
    }

    // ---- names ---------------------------------------------------------------------------

    private static int indexOf(List<ExternalSystemTableEntity> known, Table table) {
        for (int i = 0; i < known.size(); i++) {
            var name = String.valueOf(known.get(i).name());
            if (name.equalsIgnoreCase(table.name()) || name.equalsIgnoreCase(table.schema() + "." + table.name())) {
                return i;
            }
        }
        return -1;
    }

    private static String qualified(ImportDatabaseCommand command, Table table) {
        return command.schema() == null || table.schema() == null ? table.name() : table.schema() + "." + table.name();
    }

    /** What the structure says that a model of a row does not. */
    private static String describe(Table table) {
        var said = new ArrayList<String>();
        Optional.ofNullable(words(table.remarks(), ".")).ifPresent(said::add);
        if (!table.key().isEmpty()) {
            said.add("Key: " + String.join(", ", table.key()) + ".");
        }
        table.references().forEach((column, other) -> said.add(column + " points to " + other + "."));
        table.columns().stream().filter(c -> c.remarks() != null && !isLabel(c)).forEach(c -> said.add(c.name() + ": " + words(c.remarks(), ".")));
        return said.isEmpty() ? null : String.join(" ", said);
    }

    /** What somebody wrote in the database, in one line and ending so; null when nobody did. */
    private static String words(String remarks, String end) {
        if (remarks == null || remarks.isBlank()) {
            return null;
        }
        var line = remarks.strip().replaceAll("\\s+", " ");
        return line.matches(".*[.!?:;]") ? line : line + end;
    }

    /** What a record cannot call a component of its own. */
    private static final java.util.Set<String> TAKEN = java.util.Set.of("clone", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait");

    /** A column called like a word of Java gets an underscore, which reading its rows does not look at. */
    private static String fieldName(String column) {
        var name = camel(column);
        return javax.lang.model.SourceVersion.isKeyword(name) || TAKEN.contains(name) ? name + "_" : name;
    }

    private static List<String> words(String name) {
        var words = new ArrayList<String>();
        for (var word : name.replaceAll("([a-z0-9])([A-Z])", "$1 $2").split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                words.add(word.toLowerCase(Locale.ROOT));
            }
        }
        return words;
    }

    private static String kebab(String name) {
        return String.join("-", words(name));
    }

    private static String pascal(String name) {
        var all = join(words(name));
        return all.isEmpty() || Character.isDigit(all.charAt(0)) ? "T" + all : all;
    }

    private static String camel(String name) {
        var all = join(words(name));
        return all.isEmpty() || Character.isDigit(all.charAt(0)) ? "c" + all : Character.toLowerCase(all.charAt(0)) + all.substring(1);
    }

    private static String join(Collection<String> words) {
        var all = new StringBuilder();
        words.forEach(w -> all.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)));
        return all.toString();
    }

    /** As the generated code matches a column with a field: ignoring case and underscores. */
    private static String plain(String name) {
        return name.replaceAll("[^\\p{L}\\p{N}]", "").toLowerCase(Locale.ROOT);
    }
}
