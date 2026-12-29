package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The database of a system that already exists, read into the model: its tables and what their rows are. */
class ImportDatabaseMojoTest {

    @TempDir
    Path tmp;
    String url;
    Path model;

    @BeforeEach
    void aDatabaseAndAModel() throws Exception {
        url = "jdbc:h2:mem:" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        sql("create table CLIENTES (COD_CLI varchar(20) primary key, NOM_CLI varchar(80) not null, ALTA date, ACTIVO boolean)",
                "create table PEDIDOS (ID bigint primary key, COD_CLI varchar(20) not null references CLIENTES(COD_CLI), LINEAS int, "
                        + "TOTAL decimal(12,2), CREADO_EN timestamp)",
                "comment on table PEDIDOS is 'Los pedidos de la tienda.'",
                "create table PEDIDOSX (ID int)",
                "create view RESUMEN as select COD_CLI from PEDIDOS");
        model = Files.createDirectories(tmp.resolve(ModuxModel.DEFAULT_PATH));
        Files.writeString(model.resolve("index.yaml"), "formatVersion: 1\ncounts: {}\n");
    }

    @Test
    void eachTableIsOneOfTheSystemWithTheModelOfItsRows() throws Exception {
        importing(null);

        var tables = system().tables();
        assertEquals(List.of("CLIENTES", "PEDIDOS", "PEDIDOSX"), tables.stream().map(ExternalSystemTableEntity::name).sorted().toList(),
                "a view is not a table");
        var orders = table("PEDIDOS");
        assertEquals("tbl-erp-viejo-pedidos", orders.id());
        assertEquals("Los pedidos de la tienda. Key: ID. COD_CLI points to CLIENTES.", orders.description());
        assertEquals("id:number, codCli:string, lineas:integer, total:number, creadoEn:dateTime", fields("PEDIDOS"));
        assertEquals("codCli:string, nomCli:string, alta:date, activo:bool", fields("CLIENTES"));
        assertEquals(List.of("codCli", "nomCli"), row("CLIENTES").fields().stream()
                .filter(f -> f.validations() != null && !f.validations().isEmpty()).map(ModelFieldEntity::name).toList(), "what cannot be null is required");
        try (var files = Files.walk(tmp)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                assertFalse(Files.readString(file).contains("jdbc:"), "where it is, and with which user, is not the model's");
            }
        }
    }

    @Test
    void whatTheDatabaseSaysOfAColumnIsKeptAndAWordOfJavaIsNoName() throws Exception {
        sql("create table ARTICULOS (\"CLASS\" varchar(3) primary key, \"NOTIFY\" boolean, PVP decimal(8,2), IND_B varchar(1))",
                "comment on table ARTICULOS is 'Lo que se vende'",
                "comment on column ARTICULOS.PVP is 'Precio de venta'",
                "comment on column ARTICULOS.IND_B is 'S si se puede vender sin existencias, N si no, y vacío en los de antes de 1998'");
        importing("ARTICULOS");
        assertEquals("class_:string, notify_:bool, pvp:number, indB:string", fields("ARTICULOS"));
        assertEquals("Lo que se vende. Key: CLASS. IND_B: S si se puede vender sin existencias, N si no, y vacío en los de antes de 1998.",
                table("ARTICULOS").description());
        assertEquals("Precio de venta", row("ARTICULOS").fields().get(2).label());

        // read again: the same fields, and what was called by hand stays
        sql("comment on column ARTICULOS.PVP is 'Otra cosa'");
        importing("ARTICULOS");
        assertEquals("class_:string, notify_:bool, pvp:number, indB:string", fields("ARTICULOS"));
        assertEquals("Precio de venta", row("ARTICULOS").fields().get(2).label());
    }

    @Test
    void onlyTheTablesAskedFor() throws Exception {
        importing("pedidos");
        assertEquals(List.of("PEDIDOS"), system().tables().stream().map(ExternalSystemTableEntity::name).toList());
        importing("clientes");
        assertEquals(2, system().tables().size(), "the ones read before stay");
    }

    @Test
    void readingItAgainBringsWhatChangedAndKeepsWhatWasAddedByHand() throws Exception {
        importing("PEDIDOS");
        var file = model.resolve("models/model-erp-viejo-pedidos.yaml");
        var text = Files.readString(file);
        assertTrue(text.contains("name: \"lineas\"") || text.contains("name: lineas"), text);
        Files.writeString(file, text.replaceAll("(?m)^( *)name: \"?total\"?$", "$1name: \"TOTAL\"\n$1label: \"Importe\"")
                .replaceFirst("(?m)^( *)(- id: .*)$", "$1- {id: que, name: queHaPasado, basicType: true, type: string, systemValue: CHANGE_KIND}\n$1$2"));
        var systemFile = model.resolve("externalSystems/ext-erp-viejo.yaml");
        Files.writeString(systemFile, Files.readString(systemFile)
                .replaceAll("(?m)^( *)name: \"?PEDIDOS\"?$", "$0\n$1changeCapture: POSTGRES"));
        sql("alter table PEDIDOS drop column LINEAS", "alter table PEDIDOS add NOTA varchar(200)");

        importing("PEDIDOS");

        assertEquals("id:number, codCli:string, TOTAL:number, creadoEn:dateTime, nota:string, queHaPasado:string", fields("PEDIDOS"));
        assertEquals("Importe", row("PEDIDOS").fields().get(2).label());
        assertEquals(ExternalSystemTableEntity.ChangeCapture.POSTGRES, table("PEDIDOS").changeCapture());
        assertEquals(1, system().tables().size());
    }

    @Test
    void whatCannotBeReadIsSaidAndNothingIsWritten() {
        assertTrue(assertThrows(MojoExecutionException.class, () -> importing("nada")).getMessage().contains("No tables to import"));
        url = "jdbc:sybase:whatever";
        assertTrue(assertThrows(MojoExecutionException.class, () -> importing(null)).getMessage().contains("<dependencies>"));
        assertFalse(Files.exists(model.resolve("externalSystems")));
    }

    private void importing(String tables) throws Exception {
        var mojo = new ImportDatabaseMojo();
        set(mojo, "modelPath", model.toString());
        set(mojo, "system", "ERP viejo");
        set(mojo, "dbUrl", url);
        set(mojo, "dbTables", tables);
        mojo.execute();
    }

    private void sql(String... statements) throws Exception {
        try (var connection = DriverManager.getConnection(url); var statement = connection.createStatement()) {
            for (var sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private ExternalSystemEntity system() throws Exception {
        return ModuxModel.read(model).data().externalSystems().getFirst();
    }

    private ExternalSystemTableEntity table(String name) throws Exception {
        return system().tables().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    private ModelEntity row(String table) throws Exception {
        var id = table(table).modelId();
        return ModuxModel.read(model).data().models().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private String fields(String table) throws Exception {
        return row(table).fields().stream().map(f -> f.name() + ":" + f.type()).collect(Collectors.joining(", "));
    }

    private static void set(Object target, String field, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }
}
