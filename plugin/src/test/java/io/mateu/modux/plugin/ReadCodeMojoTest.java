package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A small old shop, compiled here: what it is known to do is what has to be read. */
class ReadCodeMojoTest {

    @TempDir
    Path tmp;

    private static final Map<String, String> SHOP = new LinkedHashMap<>();

    static {
        SHOP.put("javax/persistence/Entity", "package javax.persistence; public @interface Entity { String name() default \"\"; }");
        SHOP.put("javax/persistence/Table", "package javax.persistence; public @interface Table { String name() default \"\"; }");
        SHOP.put("javax/persistence/JoinTable", "package javax.persistence; public @interface JoinTable { String name() default \"\"; }");
        SHOP.put("com/acme/shop/customers/Customer", """
                package com.acme.shop.customers;
                @javax.persistence.Entity @javax.persistence.Table(name = "CUSTOMERS")
                public class Customer {
                    @javax.persistence.JoinTable(name = "customer_tags") java.util.List<String> tags;
                    public String name() { return ""; }
                }""");
        SHOP.put("com/acme/shop/customers/Vip", "package com.acme.shop.customers; @javax.persistence.Entity public class Vip extends Customer { }");
        SHOP.put("com/acme/shop/customers/Debt", """
                package com.acme.shop.customers;
                public class Debt {
                    boolean owes(Customer c) { return new com.acme.shop.orders.Orders().of(c) > 0; }
                }""");
        SHOP.put("com/acme/shop/orders/Orders", """
                package com.acme.shop.orders;
                import com.acme.shop.customers.Customer;
                public class Orders {
                    static final String MOVE = "update shop.orders set state = 1";
                    java.util.List<Customer> last;
                    public int of(Customer c) {
                        String extra = c.name();
                        run("select count(*) from orders o, `order_lines` l join lost_table x on x.id = o.id where o.name = '" + extra + "'");
                        run("delete from audit where 1 = 1");
                        return 0;
                    }
                    void all(String table) { run("select * from " + table); }
                    void log() { run("Cannot read the lines from customers"); }
                    void run(String sql) { }
                }""");
        SHOP.put("com/acme/shop/reports/Report", """
                package com.acme.shop.reports;
                public class Report {
                    void print() throws Exception {
                        StringBuilder sql = new StringBuilder();
                        sql.append("select o.id ").append(System.nanoTime()).append(" from orders o ").append(1).append(" left join customers c on c.id = o.customer");
                        Runnable later = () -> new com.acme.shop.orders.Orders();
                        Class.forName("com.acme." + sql);
                    }
                    void close() { String s = "insert into audit (id) values (1)"; }
                }""");
    }

    private Path classes() throws Exception {
        var src = tmp.resolve("src");
        var out = Files.createDirectories(tmp.resolve("classes"));
        var args = new ArrayList<>(List.of("-g", "-proc:none", "-d", out.toString()));
        for (var e : SHOP.entrySet()) {
            var file = src.resolve(e.getKey() + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, e.getValue());
            args.add(file.toString());
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));
        return out;
    }

    /** The classes in a .war, as they were delivered: the system in one place, its libraries in another. */
    private Path war(boolean ownInLibrary) throws Exception {
        var classes = classes();
        var library = new ByteArrayOutputStream();
        var war = tmp.resolve("shop.war");
        try (var out = new ZipOutputStream(Files.newOutputStream(war)); var lib = new ZipOutputStream(library)) {
            try (var files = Files.walk(classes)) {
                for (var f : (Iterable<Path>) files.filter(Files::isRegularFile).sorted()::iterator) {
                    var name = classes.relativize(f).toString();
                    var own = name.startsWith("com/acme") && !(ownInLibrary && name.contains("/reports/"));
                    (own ? out : lib).putNextEntry(new ZipEntry((own ? "WEB-INF/classes/" : "") + name));
                    (own ? out : lib).write(Files.readAllBytes(f));
                }
            }
            lib.finish();
            out.putNextEntry(new ZipEntry("WEB-INF/lib/other.jar"));
            out.write(library.toByteArray());
            out.putNextEntry(new ZipEntry("WEB-INF/classes/db/V1.sql"));
            out.write("CREATE TABLE IF NOT EXISTS `orders` (id int);\ncreate table order_lines (id int); create table CUSTOMERS (id int); create table customer_tags (id int); create table audit (id int);".getBytes());
            out.putNextEntry(new ZipEntry("WEB-INF/beans.xml"));
            out.write("<beans xmlns=\"http://www.springframework.org/schema/beans\"/>".getBytes());
        }
        return war;
    }

    @Test
    void theModulesSayWhoUsesWhomAndWhere() throws Exception {
        var code = LegacyCode.read(classes(), "com.acme.shop", 1, List.of());

        assertEquals(Set.of("customers", "orders", "reports"), code.classes.keySet());
        assertEquals(Set.of("orders"), code.uses.get("reports").keySet());
        assertEquals(List.of("Debt.owes:3 Orders.new", "Debt.owes:3 Orders.of"),
                code.uses.get("customers").get("orders").stream().map(u -> u.place() + " " + u.target()).toList());
        assertTrue(code.uses.get("orders").get("customers").stream().map(LegacyCode.Use::target).toList()
                .containsAll(List.of("Customer.name", "Customer (generic)", "Customer (signature)")));
        assertEquals(List.of(List.of("customers", "orders")), code.cycles());
        // the way with less to change
        assertEquals(List.of(List.of("customers", "orders")), code.cuts(List.of("customers", "orders")));
    }

    @Test
    void theTablesAreCheckedAgainstTheOnesThatExist() throws Exception {
        var code = LegacyCode.read(war(false), null, 1, List.of());

        assertEquals("com/acme/shop", code.base);
        assertTrue(code.checked);
        assertEquals(Set.of("audit", "customer_tags", "customers", "order_lines", "orders"), code.tables.keySet());
        // an entity that extends another is in its table; a sentence that names a table is not a query
        assertEquals(Map.of(
                LegacyCode.Access.MAPS, Map.of("customers", Set.of("Customer", "Vip")),
                LegacyCode.Access.READS, Map.of("reports", Set.of("Report.print:5"))), code.tables.get("customers"));
        assertEquals(Set.of("orders", "reports"), code.tables.get("orders").get(LegacyCode.Access.READS).keySet());
        assertEquals(Set.of("orders"), code.tables.get("orders").get(LegacyCode.Access.WRITES).keySet());
        assertEquals(Set.of("orders", "reports"), code.writers("audit"));
        assertEquals(Set.of("lost_table"), code.doubtful.keySet());
        assertEquals(Set.of("Orders.all:12"), code.unseen.get(LegacyCode.PIECES));
        assertTrue(code.unseen.keySet().containsAll(Set.of(LegacyCode.REFLECTION, LegacyCode.SPRING)));
    }

    @Test
    void aModuleOfTheSystemMayBeAmongItsLibraries() throws Exception {
        var war = war(true);

        assertFalse(LegacyCode.read(war, null, 1, List.of()).classes.keySet().contains("reports"));
        assertTrue(LegacyCode.read(war, "com.acme.shop", 1, List.of()).classes.keySet().contains("reports"));
        assertTrue(LegacyCode.read(war, "com.acme", 2, List.of()).classes.keySet().contains("shop.reports"));
    }

    private ReadCodeMojo mojo(Path code, String basePackage) throws Exception {
        var mojo = new ReadCodeMojo();
        for (var e : Map.of("system", "Old Shop", "code", code.toString(), "output", tmp.resolve("docs").toString(), "modelPath", tmp.resolve("store.yaml").toString()).entrySet()) set(mojo, e.getKey(), e.getValue());
        set(mojo, "basePackage", basePackage);
        return mojo;
    }

    private static void set(Object target, String field, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    void theDocumentIsTheSameEveryTimeAndSaysWhatToCut() throws Exception {
        var war = war(false);
        mojo(war, "com.acme.shop").execute();
        var md = Files.readString(tmp.resolve("docs/old-shop.md"));
        var json = Files.readString(tmp.resolve("docs/old-shop.json"));
        mojo(war, "com.acme.shop").execute();

        assertEquals(md, Files.readString(tmp.resolve("docs/old-shop.md")));
        assertEquals(json, Files.readString(tmp.resolve("docs/old-shop.json")));
        for (var line : List.of("| audit |  | orders, reports |  |", "| customers | orders | 2 | `Debt.owes:3 → Orders.new`, `Debt.owes:3 → Orders.of` |",
                "| `orders.Orders` | 2 | customers |")) assertTrue(md.contains(line), line + "\n" + md);
        assertFalse(md.contains(tmp.toString()));
        var data = new ObjectMapper().readTree(json);
        assertEquals(2, data.path("cycles").get(0).path("cut").get(0).path("places").asInt());
        assertEquals(2, data.path("tables").get(0).path("writtenBy").size());
    }

    @Test
    void theImportedTablesSayWhichNamesAreTables() throws Exception {
        Files.writeString(tmp.resolve("store.yaml"), """
                projects: [{id: "p", name: "p"}]
                externalSystems:
                - {id: "ext-old-shop", name: "Old Shop", tables: [{id: "t1", name: "public.ORDERS"}, {id: "t2", name: "audit"}]}
                """);
        mojo(classes(), "com.acme.shop").execute();

        var data = new ObjectMapper().readTree(tmp.resolve("docs/old-shop.json").toFile());
        // those of a class are tables too: it says so
        assertEquals(List.of("audit", "customer_tags", "customers", "orders"), data.path("tables").findValuesAsText("name"));
        assertTrue(data.path("notAmongTheTables").has("lost_table"));
    }

    @Test
    void aPackageThatIsNotThereIsToldWithTheOnesThatAre() throws Exception {
        var mojo = mojo(war(false), "com.acme.store");

        var refused = assertThrows(MojoExecutionException.class, mojo::execute).getMessage();
        assertTrue(refused.contains("com.acme.store") && refused.contains("com.acme.shop ("), refused);
        assertFalse(Files.exists(tmp.resolve("docs")));
    }
}
