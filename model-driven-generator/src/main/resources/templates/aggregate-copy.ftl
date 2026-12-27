<#assign base = project.packageName + "." + module.slug>
<#assign entity = aggregate.name + "Entity">
<#macro read f from><#if f.enumeration??>TakeoverRegister.oneOf("${f.name}", Payloads.text(Payloads.get(${from}, "${f.name}")), java.util.List.of(<#list f.enumeration as v>"${jstr(v)}"<#sep>, </#sep></#list>))<#elseif f.childClass??>${f.childClass}.fromJson(Payloads.text(Payloads.get(${from}, "${f.name}")))<#else>Payloads.${f.as}(Payloads.get(${from}, "${f.name}"))</#if></#macro>
package ${base}.infra.out.persistence;

import ${base}.application.mappers.Payloads;
import ${base}.application.out.Takeover;
import ${base}.infra.out.takeover.TakeoverRegister;
<#if kept.table??>
import java.sql.DriverManager;
import java.sql.SQLException;
</#if>
import java.util.ArrayList;
import java.util.HashMap;
<#if kept.table??>
import java.util.HashSet;
</#if>
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
<#if kept.table??>
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
</#if>
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ${aggregate.name}, while it is still kept in ${javaComment(kept.system)}: a copy of what it has<#if kept.table??> in ${javaComment(kept.table)}</#if>, known by ${kept.key?map(k -> k.name)?join(" and ")}.
 *
 * <p>It is written as it comes. No rule of ${aggregate.name} is checked, because it was already so, and no event is
 * told, because it did not happen here. Fields nobody there fills keep what they had.
 */
@Service("${module.slug}${aggregate.name}Copy")
public class ${aggregate.name}Copy implements Takeover.Copy {

    static final String NAME = "${aggregate.name}";
    static final String SYSTEM = "${kept.system?j_string}";
<#if kept.table??>
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(${aggregate.name}Copy.class);
    /** How many differences are told one by one. */
    private static final int TOLD = 200;
</#if>

    private final ${aggregate.name}EntityRepository rows;
    private final ${aggregate.name}DBRepository store;
    private final TakeoverRegister takeover;
    private final TransactionTemplate transaction;
<#list kept.others as o>
    private final ${o.name}EntityRepository ${o.var};
</#list>
<#if kept.mapper??>
    private final ${kept.mapper.mapperType} ${kept.mapper.var};
</#if>
<#if kept.table??>

    @Value("${r"${"}${kept.jdbcProperty}:${r"}"}")
    String jdbcUrl;

    @Value("${r"${"}${kept.userProperty}:${r"}"}")
    String jdbcUser;

    @Value("${r"${"}${kept.passwordProperty}:${r"}"}")
    String jdbcPassword;
</#if>

    public ${aggregate.name}Copy(${aggregate.name}EntityRepository rows, ${aggregate.name}DBRepository store, TakeoverRegister takeover, PlatformTransactionManager transactions<#list kept.others as o>,
            ${o.name}EntityRepository ${o.var}</#list><#if kept.mapper??>,
            ${kept.mapper.mapperType} ${kept.mapper.var}</#if>) {
        this.rows = rows;
        this.store = store;
        this.takeover = takeover;
        this.transaction = new TransactionTemplate(transactions);
<#list kept.others as o>
        this.${o.var} = ${o.var};
</#list>
<#if kept.mapper??>
        this.${kept.mapper.var} = ${kept.mapper.var};
</#if>
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String system() {
        return SYSTEM;
    }

    @Override
    public void told(Payloads.Change change) {
        transaction.executeWithoutResult(tx -> {
            if (takeover.stillThere(NAME)) copy(change);
        });
    }

    private void copy(Payloads.Change change) {
        var said = translated(change.row());
        var before = find(said).orElse(null);
        if (change.deleted()) {
            if (before != null) {
                store.drop(before);
                takeover.gone(NAME, before.getId());
            }
            return;
        }
        var saved = store.keep(before, entity(said, change, before<#if kept.others?has_content>, true</#if>));
<#list kept.fields?filter(f -> f.other??) as f>
        if (<@knows f/>) takeover.waits(NAME, saved.getId(), "${f.name}", "${f.other}", saved.get${f.name?cap_first}() != null ? null : Payloads.text(Payloads.get(said, "${f.name}")));
</#list>
<#if kept.key?size == 1>
        takeover.arrived(NAME, key(saved), saved.getId());
</#if>
    }
<#macro knows f>change.knows(${f.knows})</#macro>

    /** The row as ${aggregate.name} calls what it has. */
    private Map<String, Object> translated(Map<String, Object> row) {
        return <#if kept.translate??>${kept.translate?replace("$", "row")}<#else>row</#if>;
    }

    private Optional<${entity}> find(Map<String, Object> said) {
<#list kept.key as k>
        var its${k.name?cap_first} = Payloads.${k.as}(Payloads.get(said, "${k.name}"));
</#list>
        if (<#list kept.key as k>its${k.name?cap_first} == null<#sep> || </#sep></#list>) {
            throw new IllegalArgumentException("It came without ${kept.key?map(k -> k.name)?join(" and ")}, so nobody knows which ${aggregate.name} it is<#if kept.table??>. If it was deleted there, only its primary key was told: ALTER TABLE ${jstr(kept.table)} REPLICA IDENTITY FULL</#if>");
        }
        return rows.${kept.finder}(<#list kept.key as k>its${k.name?cap_first}<#sep>, </#sep></#list>);
    }

    private static String key(${entity} row) {
        return <#list kept.key as k>row.get${k.name?cap_first}()<#sep> + " · " + </#sep></#list><#if kept.key?size == 1> + ""</#if>;
    }

<#if kept.others?has_content>
    /** @param copying it is going to be written: what it points to is waited for if it is arriving right now */
</#if>
    private ${entity} entity(Map<String, Object> said, Payloads.Change change, ${entity} before<#if kept.others?has_content>, boolean copying</#if>) {
        return new ${entity}(
                before == null ? null : before.getId()<#list kept.fields as f>,
                <#if f.taken><#if f.knows?has_content>before != null && !<@knows f/> ? before.get${f.name?cap_first}() : </#if><#if f.other??>Payloads.${f.as}(${f.other?uncap_first}Called(Payloads.text(Payloads.get(said, "${f.name}")), copying))<#else><@read f "said"/></#if><#else>before == null ? ${f.initial} : before.get${f.name?cap_first}()</#if></#list><#if aggregate.versioned!false>,
                before == null ? null : before.getVersion()</#if>
        );
    }
<#list kept.others as o>

    /** The id here of what is called so there; null while it has not arrived. */
    private Long ${o.name?uncap_first}Called(String key, boolean copying) {
        if (key == null || key.isBlank()) return null;
        var found = ${o.var}.${o.finder}(Payloads.${o.as}(key));
        if (found.isEmpty() && copying) {
            // it may be being copied at this very moment, without knowing that somebody waits for it
            takeover.finish("${o.name}");
            found = ${o.var}.${o.finder}(Payloads.${o.as}(key));
        }
        return found.map(${o.name}Entity::getId).orElse(null);
    }
</#list>

    @Override
    public void point(long id, String field, long to) {
<#if kept.fields?filter(f -> f.other??)?has_content>
        rows.findById(id).ifPresent(before -> store.keep(before, new ${entity}(
                before.getId()<#list kept.fields as f>,
                <#if f.other??>field.equals("${f.name}") ? Payloads.${f.as}(to) : </#if>before.get${f.name?cap_first}()</#list><#if aggregate.versioned!false>,
                before.getVersion()</#if>)));
<#else>
        throw new UnsupportedOperationException("${aggregate.name} points to nothing that is taken over");
</#if>
    }
<#if kept.table??>

    // ---- the whole table there ----------------------------------------------------------------

    @Override
    public Takeover.Differences differences() {
        var seen = new HashSet<Long>();
        var first = new ArrayList<Takeover.Difference>();
        var count = new long[2];
        read(row -> {
            count[0]++;
            ${entity} ours;
            ${entity} theirs;
            try {
                var said = translated(row);
                ours = find(said).orElse(null);
                theirs = entity(said, told(row), ours<#if kept.others?has_content>, false</#if>);
            } catch (RuntimeException e) {
                note(first, count, new Takeover.Difference(called(row), Takeover.Difference.Kind.CANNOT_BE_COPIED, Map.of(), Map.of(), e.getMessage()));
                return;
            }
            var not = new LinkedHashMap<String, Object>();
            var is = new LinkedHashMap<String, Object>();
            if (ours != null) {
                seen.add(ours.getId());
<#list kept.fields?filter(f -> f.taken && !f.childClass??) as f>
                compare("${f.name}", theirs.get${f.name?cap_first}(), ours.get${f.name?cap_first}(), ${(f.personal!false)?c}, not, is);
</#list>
                if (not.isEmpty()) return;
            }
            note(first, count, new Takeover.Difference(key(theirs), ours == null ? Takeover.Difference.Kind.ONLY_THERE : Takeover.Difference.Kind.NOT_THE_SAME, not, is, null));
        });
        for (var id : onlyHere(seen)) {
            rows.findById(id).ifPresent(row -> note(first, count, new Takeover.Difference(key(row), Takeover.Difference.Kind.ONLY_HERE, Map.of(), Map.of(), null)));
        }
        return new Takeover.Differences(count[0], count[1], first);
    }

    /** The ones here that nobody there has. */
    private ArrayList<Long> onlyHere(Set<Long> seen) {
        var only = new ArrayList<Long>();
        var page = rows.findAll(PageRequest.of(0, 1000, Sort.by("id")));
        while (true) {
            page.map(${entity}::getId).filter(id -> !seen.contains(id)).forEach(only::add);
            if (!page.hasNext()) return only;
            page = rows.findAll(page.nextPageable());
        }
    }

    private static void note(ArrayList<Takeover.Difference> first, long[] count, Takeover.Difference difference) {
        count[1]++;
        if (first.size() < TOLD) first.add(difference);
    }

    /** @param personal that they are not the same is told; what they say is not */
    private static void compare(String field, Object theirs, Object ours, boolean personal, Map<String, Object> not, Map<String, Object> is) {
        if (TakeoverRegister.same(theirs, ours)) return;
        not.put(field, personal ? "…" : theirs);
        is.put(field, personal ? "…" : ours);
    }

    @Override
    public Takeover.Again again() {
        var seen = new HashSet<Long>();
        var failed = new long[1];
        read(row -> {
            try {
                transaction.executeWithoutResult(tx -> {
                    copy(told(row));
                    find(translated(row)).ifPresent(e -> seen.add(e.getId()));
                });
            } catch (RuntimeException e) {
                failed[0]++;
                log.warn("{}: {} of {} cannot be copied: {}", NAME, called(row), SYSTEM, e.getMessage());
            }
        });
        if (failed[0] > 0) return new Takeover.Again(seen.size(), failed[0]);
        for (var id : onlyHere(seen)) {
            transaction.executeWithoutResult(tx -> rows.findById(id).ifPresent(row -> {
                store.drop(row);
                takeover.gone(NAME, id);
            }));
        }
        log.info("{}: {} rows copied again from {}", NAME, seen.size(), SYSTEM);
        return new Takeover.Again(seen.size(), 0);
    }

    /** What there it is called, for a row that cannot be translated. */
    private static String called(Map<String, Object> row) {
<#if kept.keyColumns?has_content>
        return java.util.stream.Stream.of(${kept.keyColumns}).map(c -> String.valueOf(Payloads.get(row, c))).collect(java.util.stream.Collectors.joining(" · "));
<#else>
        return "?";
</#if>
    }

    private static Payloads.Change told(Map<String, Object> row) {
        return new Payloads.Change(row, "EXISTING", null, Set.of());
    }

    /** Row by row, only the ones that are to be copied. */
    private void read(Consumer<Map<String, Object>> each) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) throw new IllegalStateException("${kept.jdbcProperty} is not set: where ${jstr(kept.table)} is");
        try (var connection = DriverManager.getConnection(jdbcUrl, jdbcUser, jdbcPassword)) {
            connection.setReadOnly(true);
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.setFetchSize(500);
                try (var result = statement.executeQuery("SELECT * FROM ${jstr(kept.table)}")) {
                    var meta = result.getMetaData();
                    while (result.next()) {
                        var row = new HashMap<String, Object>();
                        for (int i = 1; i <= meta.getColumnCount(); i++) {
                            var zoned = meta.getColumnTypeName(i).toLowerCase(java.util.Locale.ROOT).matches("timestamptz|.*with time zone.*");
                            row.put(meta.getColumnLabel(i), zoned ? result.getObject(i, java.time.OffsetDateTime.class) : result.getObject(i));
                        }
<#if kept.kindField??>
                        row.put(${kept.kindField}, "EXISTING");
</#if>
<#if kept.filter??>
                        if (!Payloads.holds(${kept.filter}, row)) continue;
</#if>
                        each.accept(row);
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("${jstr(kept.table)} of " + SYSTEM + " cannot be read: " + e.getMessage(), e);
        }
    }
<#else>

    /** It comes in messages: there is no table to look at. */
    @Override
    public Takeover.Differences differences() {
        return new Takeover.Differences(0, 0, new ArrayList<>());
    }

    @Override
    public Takeover.Again again() {
        throw new UnsupportedOperationException("${aggregate.name} comes in messages from ${jstr(kept.system)}: they have to be sent again");
    }
</#if>
}
