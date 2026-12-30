package io.mateu.modux.plugin;

import org.springframework.asm.AnnotationVisitor;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.FieldVisitor;
import org.springframework.asm.Handle;
import org.springframework.asm.Label;
import org.springframework.asm.MethodVisitor;
import org.springframework.asm.Opcodes;
import org.springframework.asm.Type;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/**
 * What the compiled code of a system says of itself: its modules (packages), who uses whom, and which
 * tables each one touches. It reads the classes and never runs them.
 */
final class LegacyCode {

    /** One place of the code that uses a class of another module. */
    record Use(String from, String to, String place, String target) {}

    /** What a module does with a table. */
    enum Access { MAPS, WRITES, READS }

    /** A name that may be a table, and may not. */
    private record Mention(String module, String place, Access access, String name, boolean sure) {}

    private record Entity(String module, String table, boolean named, String parent) {}

    final Map<String, Set<String>> classes = new TreeMap<>();
    /** module → module it uses → the places. */
    final Map<String, Map<String, List<Use>>> uses = new TreeMap<>();
    /** table → what is done → module → the places. */
    final Map<String, Map<Access, Map<String, Set<String>>>> tables = new TreeMap<>();
    /** What looks like a table and is not among those that exist → the places. */
    final Map<String, Set<String>> doubtful = new TreeMap<>();
    /** What was seen and cannot be followed: kind → the places. */
    final Map<String, Set<String>> unseen = new TreeMap<>();
    /** The packages found outside the one asked for, for whoever got it wrong. */
    final Map<String, Integer> otherPackages = new TreeMap<>();
    int unreadable;
    /** Whether there is a list of the tables that exist to check the names against. */
    boolean checked;
    String base;

    private final int depth;
    private final boolean anyPackage;
    private final Map<String, byte[]> found = new TreeMap<>();
    private final Map<String, Entity> entities = new TreeMap<>();
    private final List<Mention> mentions = new ArrayList<>();
    private final Set<String> known = new TreeSet<>();

    static final String REFLECTION = "Calls by reflection";
    static final String SPRING = "Spring files that wire objects";
    static final String MAPPINGS = "Files that say which table a class is (Hibernate, JPA, MyBatis)";
    static final String PIECES = "SQL whose table is not in the text";
    static final String MISSING = "Classes of its package that did not come with it";
    static final String PROCEDURES = "Calls to stored procedures";

    private LegacyCode(String base, int depth) {
        this.anyPackage = base == null || base.isBlank();
        this.base = anyPackage ? null : base.trim().replace('.', '/');
        this.depth = Math.max(1, depth);
    }

    /**
     * @param code   a .jar, a .war, an .ear, or a folder with them or with classes
     * @param base   the package of the system, or null for the one all its classes share
     * @param depth  how many packages below it make a module
     * @param tables the tables that are known to exist; empty when nobody knows
     */
    static LegacyCode read(Path code, String base, int depth, Collection<String> tables) throws IOException {
        var read = new LegacyCode(base, depth);
        tables.forEach(t -> read.known.add(key(t)));
        if (Files.isDirectory(code)) {
            try (var files = Files.walk(code)) {
                for (var file : (Iterable<Path>) files.filter(Files::isRegularFile).sorted()::iterator) {
                    try (var in = Files.newInputStream(file)) {
                        read.entry(code.relativize(file).toString().replace('\\', '/'), in, false);
                    }
                }
            }
        } else {
            try (var in = Files.newInputStream(code)) {
                read.archive(in);
            }
        }
        read.analyse();
        return read;
    }

    // ---- the files -----------------------------------------------------------------------

    private void archive(InputStream in) throws IOException {
        var zip = new ZipInputStream(in);
        for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
            if (!e.isDirectory()) entry(e.getName(), zip, true);
        }
    }

    private void entry(String name, InputStream in, boolean packed) throws IOException {
        var lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".class")) {
            if (!name.contains("META-INF/versions/") && !name.endsWith("module-info.class") && !name.endsWith("package-info.class")) bytecode(in.readAllBytes());
        } else if (lower.matches(".*\\.(jar|war|ear)")) {
            // the libraries a system carries are not the system, unless its package says so
            if (!(anyPackage && packed && lower.matches("(.*/)?lib/[^/]*\\.jar"))) archive(new ByteArrayInputStream(in.readAllBytes()));
        } else if (lower.endsWith(".sql")) {
            var m = CREATE.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            while (m.find()) known.add(key(m.group(1)));
        } else if (lower.endsWith(".xml")) {
            var text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (text.contains("<beans") && text.contains("springframework.org")) unseen(SPRING, name);
            if (text.contains("<hibernate-mapping") || text.contains("<entity-mappings") || text.contains("<mapper namespace") || text.contains("<sqlMap")) unseen(MAPPINGS, name);
        }
    }

    private void bytecode(byte[] bytes) {
        try {
            var name = new ClassReader(bytes).getClassName();
            if (anyPackage || name.startsWith(base + "/")) found.putIfAbsent(name, bytes);
            else otherPackages.merge(String.join(".", first(packageOf(name).split("/"), 3)), 1, Integer::sum);
        } catch (RuntimeException e) {
            unreadable++;
        }
    }

    // ---- the classes ---------------------------------------------------------------------

    private void analyse() {
        if (anyPackage) {
            base = shared(found.keySet());
            found.keySet().removeIf(name -> {
                var other = !base.isEmpty() && !name.startsWith(base + "/");
                if (other) otherPackages.merge(String.join(".", first(packageOf(name).split("/"), 3)), 1, Integer::sum);
                return other;
            });
        }
        found.forEach((name, bytes) -> {
            try {
                new ClassReader(bytes).accept(new Reader(name), ClassReader.SKIP_FRAMES);
                classes.computeIfAbsent(module(name), k -> new TreeSet<>()).add(outer(name));
            } catch (RuntimeException e) {
                unreadable++;
            }
        });
        found.clear();
        checked = !known.isEmpty();
        if (checked) {
            // a class that says which table it is needs nobody else to say it exists
            entities.values().stream().filter(Entity::named).forEach(e -> known.add(key(e.table())));
            mentions.stream().filter(m -> m.access() == Access.MAPS).forEach(m -> known.add(key(m.name())));
        }
        entities.forEach((name, e) -> {
            var table = tableOf(name);
            if (table != null) touch(table, Access.MAPS, e.module(), shortName(name));
        });
        for (var m : mentions) {
            var entity = m.name().contains(".") ? null : byEntityName.get(m.name());
            var table = entity != null ? tableOf(entity) : key(m.name());
            if (entity != null ? table != null : checked ? known.contains(table) : m.sure()) touch(table, m.access(), m.module(), m.place());
            else if (m.sure()) doubtful.computeIfAbsent(m.name(), k -> new TreeSet<>()).add(m.place());
        }
    }

    private final Map<String, String> byEntityName = new TreeMap<>();

    private void touch(String table, Access access, String module, String place) {
        tables.computeIfAbsent(table, k -> new TreeMap<>()).computeIfAbsent(access, k -> new TreeMap<>())
                .computeIfAbsent(module, k -> new TreeSet<>()).add(place);
    }

    /** The table of an entity: its own, the one of the entity it extends, or the one its name says. */
    private String tableOf(String name) {
        var entity = entities.get(name);
        if (entity.named()) return key(entity.table());
        if (entity.parent() != null && entities.containsKey(entity.parent())) return tableOf(entity.parent());
        var plain = key(entity.table());
        var snake = entity.table().replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
        if (!checked || known.contains(plain)) return plain;
        if (known.contains(snake)) return snake;
        doubtful.computeIfAbsent(entity.table(), k -> new TreeSet<>()).add(shortName(name));
        return null;
    }

    private void unseen(String kind, String place) {
        unseen.computeIfAbsent(kind, k -> new TreeSet<>()).add(place);
    }

    private final class Reader extends ClassVisitor {
        private final String name;
        private final String me;
        private String parent;
        private boolean entity;
        private String table;
        private String entityName;

        Reader(String name) {
            super(Opcodes.ASM9);
            this.name = name;
            this.me = module(name);
        }

        @Override
        public void visit(int version, int access, String n, String signature, String superName, String[] interfaces) {
            parent = superName;
            type(superName, shortName(name), "extends");
            for (var i : interfaces) type(i, shortName(name), "implements");
            generics(signature, shortName(name));
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            types(descriptor, shortName(name), "annotation");
            var persistence = descriptor.contains("/persistence/");
            if (persistence && descriptor.endsWith("/Entity;")) entity = true;
            return new Values(shortName(name)) {
                @Override
                public void visit(String key, Object value) {
                    if (persistence && "name".equals(key) && descriptor.endsWith("/Table;")) table = String.valueOf(value);
                    else if (persistence && "name".equals(key) && descriptor.endsWith("/Entity;")) entityName = String.valueOf(value);
                    else super.visit(key, value);
                }
            };
        }

        @Override
        public FieldVisitor visitField(int access, String field, String descriptor, String signature, Object value) {
            var place = shortName(name) + "." + field;
            types(descriptor, place, "field");
            generics(signature, place);
            if (value instanceof String text) sql(me, place, text, isSql(text));
            return new FieldVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                    types(d, place, "annotation");
                    var link = d.contains("/persistence/") && (d.endsWith("/JoinTable;") || d.endsWith("/CollectionTable;"));
                    return new Values(place) {
                        @Override
                        public void visit(String key, Object v) {
                            if (link && "name".equals(key)) mentions.add(new Mention(me, place, Access.MAPS, String.valueOf(v), true));
                            else super.visit(key, v);
                        }
                    };
                }
            };
        }

        @Override
        public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
            // what the compiler adds says again what somebody wrote elsewhere
            if ((access & Opcodes.ACC_SYNTHETIC) != 0 && !method.startsWith("lambda$")) return null;
            var place = shortName(name) + "." + (method.startsWith("lambda$") ? method.split("\\$")[1] : method.startsWith("<") ? "new" : method);
            types(descriptor, place, "signature");
            generics(signature, place);
            if (exceptions != null) for (var e : exceptions) type(e, place, "throws");
            return new Body(place);
        }

        @Override
        public void visitEnd() {
            if (!entity) return;
            var simple = simple(name);
            entities.put(name, new Entity(me, table != null ? table : entityName != null ? entityName : simple, table != null && !table.isBlank(), parent));
            byEntityName.put(entityName != null ? entityName : simple, name);
        }

        /** The texts of an annotation may be queries. */
        private class Values extends AnnotationVisitor {
            private final String place;

            Values(String place) {
                super(Opcodes.ASM9);
                this.place = place;
            }

            @Override
            public void visit(String key, Object value) {
                if (value instanceof String text) sql(me, place, text, isSql(text));
                if (value instanceof Type t) types(t.getDescriptor(), place, "annotation");
            }

            @Override
            public AnnotationVisitor visitAnnotation(String key, String descriptor) {
                return new Values(place);
            }

            @Override
            public AnnotationVisitor visitArray(String key) {
                return new Values(place);
            }
        }

        private final class Body extends MethodVisitor {
            private final String place;
            private final Map<String, String> texts = new TreeMap<>();
            private int line;

            Body(String place) {
                super(Opcodes.ASM9);
                this.place = place;
            }

            private String here() {
                return line == 0 ? place : place + ":" + line;
            }

            @Override
            public void visitLineNumber(int number, Label start) {
                line = number;
            }

            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                types(descriptor, place, "annotation");
                return new Values(place);
            }

            @Override
            public void visitMethodInsn(int opcode, String owner, String method, String descriptor, boolean isInterface) {
                type(owner, here(), "<init>".equals(method) ? "new" : method);
                if (owner.equals("java/lang/Class") && method.equals("forName") || owner.equals("java/lang/reflect/Method") && method.equals("invoke")) unseen(REFLECTION, here());
                if (method.equals("prepareCall") || owner.endsWith("/SimpleJdbcCall") && method.equals("<init>")
                        || owner.endsWith("/EntityManager") && method.contains("StoredProcedure")) unseen(PROCEDURES, here());
            }

            @Override
            public void visitFieldInsn(int opcode, String owner, String field, String descriptor) {
                type(owner, here(), field);
            }

            @Override
            public void visitTypeInsn(int opcode, String type) {
                // the constructor call that follows says it better
                if (opcode != Opcodes.NEW) type(type, here(), "type");
            }

            @Override
            public void visitLocalVariable(String variable, String descriptor, String signature, Label start, Label end, int index) {
                if ("this".equals(variable)) return;
                types(descriptor, place, "variable");
                generics(signature, place);
            }

            @Override
            public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
                if (type != null) type(type, place, "catch");
            }

            @Override
            public void visitLdcInsn(Object value) {
                if (value instanceof String text) texts.putIfAbsent(text, here());
                if (value instanceof Type t && t.getSort() != Type.METHOD) types(t.getDescriptor(), here(), "class");
            }

            @Override
            public void visitInvokeDynamicInsn(String n, String descriptor, Handle bootstrap, Object... arguments) {
                for (var argument : arguments) {
                    if (argument instanceof String text) texts.putIfAbsent(text, here());
                    if (argument instanceof Handle h && !h.getName().startsWith("lambda$")) type(h.getOwner(), here(), h.getName().equals("<init>") ? "new" : h.getName());
                }
            }

            @Override
            public void visitEnd() {
                // a query is often written in pieces: one that starts like a query tells what the others are
                var query = texts.keySet().stream().anyMatch(LegacyCode::isSql);
                texts.forEach((text, at) -> sql(me, at, text, query));
            }
        }

        private void type(String internalName, String place, String member) {
            if (internalName == null) return;
            if (internalName.startsWith("[")) {
                types(internalName, place, member);
                return;
            }
            var to = module(internalName);
            if (to == null) return;
            if (!found.containsKey(internalName)) {
                if (!base.isEmpty()) unseen(MISSING, outer(internalName).replace('/', '.'));
                return;
            }
            if (to.equals(me)) return;
            var use = new Use(me, to, place, shortName(internalName) + (Set.of("extends", "implements", "annotation", "field", "signature", "generic", "variable", "throws", "type", "catch", "class").contains(member)
                    ? " (" + member + ")" : "." + member));
            uses.computeIfAbsent(me, k -> new TreeMap<>()).computeIfAbsent(to, k -> new ArrayList<>()).add(use);
        }

        private void types(String descriptor, String place, String how) {
            var t = Type.getType(descriptor);
            if (t.getSort() == Type.METHOD) {
                type(t.getReturnType(), place, how);
                for (var a : t.getArgumentTypes()) type(a, place, how);
            } else {
                type(t, place, how);
            }
        }

        private void type(Type t, String place, String how) {
            var element = t.getSort() == Type.ARRAY ? t.getElementType() : t;
            if (element.getSort() == Type.OBJECT) type(element.getInternalName(), place, how);
        }

        /** What is between angle brackets: a list of loans uses the loan. */
        private void generics(String signature, String place) {
            if (signature == null) return;
            int inside = 0;
            for (int i = 0; i < signature.length(); i++) {
                char c = signature.charAt(i);
                if (c == '<') inside++;
                else if (c == '>') inside--;
                else if (inside > 0 && c == 'L' && "<;:+-*[>".indexOf(signature.charAt(i - 1)) >= 0) {
                    int end = i + 1;
                    while (";<".indexOf(signature.charAt(end)) < 0) end++;
                    type(signature.substring(i + 1, end), place, "generic");
                    i = end - 1;
                }
            }
        }
    }

    // ---- the tables ----------------------------------------------------------------------

    private static final String NAME = "((?:[`\"\\[]?[A-Za-z_][\\w$]*[`\"\\]]?\\.)*[`\"\\[]?[A-Za-z_][\\w$]*[`\"\\]]?)";
    private static final Pattern CREATE = Pattern.compile("(?i)\\bcreate\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?" + NAME);
    private static final Pattern START = Pattern.compile("(?is)\\s*\\(?\\s*(select|insert\\s+into|update|delete|replace\\s+into|with|merge\\s+into)\\b.*");
    private static final Pattern TOUCH = Pattern.compile("(?i)\\b(delete\\s+from|from|join|into|(?<!for )(?<!key )update)\\s+" + NAME + "(?=[\\s,;()\\u0001]|$)");
    private static final Pattern NEXT = Pattern.compile("(?i)\\G(?:\\s+(?:as\\s+)?(?!(?:where|join|left|right|inner|cross|full|on|order|group|set)\\b)\\w+)?\\s*,\\s*" + NAME + "(?=[\\s,;()]|$)");
    private static final Pattern OPEN = Pattern.compile("(?i)\\b(from|join|into|update)\\s+[`\"\\[]?(\\u0001|$)");
    private static final Pattern WORDS = Pattern.compile("(?i)\\b(select|where|join|left|inner|on|set|values|group\\s+by|order\\s+by)\\b");
    private static final Set<String> NOT_A_TABLE = Set.of("select", "in", "any", "all", "exists", "dual", "set", "values", "where", "the", "a", "an", "this", "lateral", "unnest", "only");

    private static boolean isSql(String text) {
        var m = START.matcher(text);
        if (!m.matches()) return false;
        var verb = m.group(1).toLowerCase(Locale.ROOT);
        // «update the client» is a sentence
        return switch (verb) {
            case "select", "with" -> verb.equals("select") && text.matches("(?i)\\s*select\\s+(distinct\\s+)?") || WORDS.matcher(text.strip().substring(4)).find() || text.toLowerCase(Locale.ROOT).contains(" from ") || text.contains(",");
            case "update" -> text.toLowerCase(Locale.ROOT).matches("(?s).*\\bset\\b.*") || text.matches("(?i)\\s*update\\s+(\\u0001.*)?");
            case "delete" -> text.toLowerCase(Locale.ROOT).contains(" from ");
            default -> true;
        };
    }

    private void sql(String module, String place, String text, boolean query) {
        // a piece of a query, away from the piece that starts it
        var piece = query || text.strip().toLowerCase(Locale.ROOT).matches("(?s)(from|(left |inner |right )?(outer )?join)\\s.*") || WORDS.matcher(text).results().count() > 1;
        if (!piece) return;
        var m = TOUCH.matcher(text);
        while (m.find()) {
            var verb = m.group(1).toLowerCase(Locale.ROOT);
            var access = verb.equals("from") || verb.equals("join") ? Access.READS : Access.WRITES;
            // «join l.charges» walks from what l is
            var dot = m.group(2).indexOf('.');
            if (dot > 0 && Pattern.compile("[\\w`\"\\])]\\s+" + Pattern.quote(m.group(2).substring(0, dot)) + "\\b(?!\\.)").matcher(text).find()) continue;
            mention(module, place, access, m.group(2), query);
            if (verb.equals("from")) {
                var next = NEXT.matcher(text).region(m.end(), text.length());
                while (next.find()) mention(module, place, access, next.group(1), query);
            }
        }
        if (query && OPEN.matcher(text).find()) unseen(PIECES, place);
    }

    private void mention(String module, String place, Access access, String name, boolean sure) {
        var plain = name.replaceAll("[`\"\\[\\]]", "");
        if (plain.endsWith("_")) {
            // the rest of the name is put there while running
            if (sure) unseen(PIECES, place);
            return;
        }
        // the catalog of the database is not of the system
        if (plain.toLowerCase(Locale.ROOT).matches("(information_schema|pg_catalog|sys)\\..*")) return;
        if (!NOT_A_TABLE.contains(plain.toLowerCase(Locale.ROOT))) mentions.add(new Mention(module, place, access, plain, sure));
    }

    /** A table by its name alone: the schema and the case are written in many ways. */
    private static String key(String table) {
        var plain = table.replaceAll("[`\"\\[\\]]", "");
        return plain.substring(plain.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    // ---- the modules ---------------------------------------------------------------------

    /** The module of a class, or null if it is not of the system. */
    private String module(String name) {
        if (!base.isEmpty() && !name.startsWith(base + "/")) return null;
        var rest = packageOf(name);
        rest = rest.length() <= base.length() ? "" : rest.substring(base.isEmpty() ? 0 : base.length() + 1);
        return rest.isEmpty() ? ROOT : String.join(".", first(rest.split("/"), depth));
    }

    static final String ROOT = "(top)";

    private static String[] first(String[] parts, int n) {
        return java.util.Arrays.copyOf(parts, Math.min(n, parts.length));
    }

    private static String packageOf(String name) {
        var i = name.lastIndexOf('/');
        return i < 0 ? "" : name.substring(0, i);
    }

    private static String outer(String name) {
        var i = name.indexOf('$', name.lastIndexOf('/') + 2);
        return i < 0 ? name : name.substring(0, i);
    }

    private static String simple(String name) {
        return name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('$')) + 1);
    }

    /** The class without its package: the module says where it is. */
    private static String shortName(String name) {
        return outer(name).substring(outer(name).lastIndexOf('/') + 1);
    }

    /** The deepest package nine of every ten classes are in: some systems carry a few of somebody else's. */
    private static String shared(Set<String> names) {
        for (var at = ""; ; ) {
            var next = new TreeMap<String, Integer>();
            for (var name : names) {
                var p = packageOf(name);
                if (p.length() > at.length() && (at.isEmpty() || p.startsWith(at + "/"))) {
                    var end = p.indexOf('/', at.isEmpty() ? 0 : at.length() + 1);
                    next.merge(end < 0 ? p : p.substring(0, end), 1, Integer::sum);
                }
            }
            var most = next.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            if (most == null || most.getValue() * 10 < names.size() * 9) return at;
            at = most.getKey();
        }
    }

    // ---- the cycles ----------------------------------------------------------------------

    /** The groups of modules that need each other, the biggest first. */
    List<List<String>> cycles() {
        var groups = new LinkedHashSet<List<String>>();
        for (var module : classes.keySet()) {
            var back = new TreeSet<String>();
            for (var other : reached(module)) if (reached(other).contains(module)) back.add(other);
            if (back.size() > 1) groups.add(List.copyOf(back));
        }
        return groups.stream().sorted(java.util.Comparator.comparing((List<String> g) -> -g.size())).toList();
    }

    private final Map<String, Set<String>> reachable = new TreeMap<>();

    private Set<String> reached(String from) {
        var known = reachable.get(from);
        if (known != null) return known;
        var seen = new TreeSet<String>();
        var pending = new java.util.ArrayDeque<>(uses.getOrDefault(from, Map.of()).keySet());
        while (!pending.isEmpty()) {
            var next = pending.pop();
            if (seen.add(next)) pending.addAll(uses.getOrDefault(next, Map.of()).keySet());
        }
        reachable.put(from, seen);
        return seen;
    }

    int places(String from, String to) {
        return uses.getOrDefault(from, Map.of()).getOrDefault(to, List.of()).size();
    }

    /**
     * What to cut so that a group is no longer one: its modules are put in order, each before those it
     * uses, and what goes against the order is what is left over. It is a good set, not proven to be the smallest.
     */
    List<List<String>> cuts(List<String> group) {
        var left = new TreeSet<>(group);
        var order = new ArrayList<String>();
        var end = new java.util.ArrayDeque<String>();
        while (!left.isEmpty()) {
            String best = null;
            int bestScore = Integer.MIN_VALUE;
            boolean last = false;
            for (var m : left) {
                int out = left.stream().mapToInt(o -> places(m, o)).sum();
                int in = left.stream().mapToInt(o -> places(o, m)).sum();
                int score = out == 0 || in == 0 ? Integer.MAX_VALUE : out - in;
                if (score > bestScore) {
                    best = m;
                    bestScore = score;
                    last = out == 0;
                }
            }
            left.remove(best);
            if (last) end.addFirst(best);
            else order.add(best);
        }
        order.addAll(end);
        // moving one module at a time while it leaves less to cut
        for (boolean better = true; better; ) {
            better = false;
            for (var m : group) {
                int at = order.indexOf(m);
                int bestAt = at, gain = 0;
                for (int step : new int[]{-1, 1}) {
                    int sum = 0;
                    for (int i = at + step; i >= 0 && i < order.size(); i += step) {
                        // passing over another turns what each one needs of the other
                        sum += step * (places(order.get(i), m) - places(m, order.get(i)));
                        if (sum > gain) {
                            gain = sum;
                            bestAt = i;
                        }
                    }
                }
                if (gain > 0) {
                    order.remove(at);
                    order.add(bestAt, m);
                    better = true;
                }
            }
        }
        var cuts = new ArrayList<List<String>>();
        for (int i = 0; i < order.size(); i++) {
            for (int j = 0; j < i; j++) if (places(order.get(i), order.get(j)) > 0) cuts.add(List.of(order.get(i), order.get(j)));
        }
        cuts.sort(java.util.Comparator.comparing((List<String> c) -> places(c.get(0), c.get(1))).thenComparing(c -> c.get(0) + " " + c.get(1)));
        return cuts;
    }

    /** The modules that write a table, by mapping it or in SQL. */
    Set<String> writers(String table) {
        var writers = new TreeSet<String>();
        writers.addAll(tables.get(table).getOrDefault(Access.MAPS, Map.of()).keySet());
        writers.addAll(tables.get(table).getOrDefault(Access.WRITES, Map.of()).keySet());
        return writers;
    }
}
