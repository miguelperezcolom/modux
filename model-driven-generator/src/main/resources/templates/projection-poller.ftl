package ${project.packageName}.${module.slug}.infra.in.projection;

import ${project.packageName}.${module.slug}.application.mappers.Payloads;
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.entityClassName};
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.className}EntityRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * The ${javaComment(readModel.name)} read model mirrors <#if poll.kind == "api">what ${javaComment(poll.system)}'s ${javaComment(poll.source)} answers (GET ${javaComment(poll.path)} at
 * {@code ${javaComment(poll.urlProperty)}})<#else>the ${javaComment(poll.source)} table of ${javaComment(poll.system)} (JDBC at {@code ${javaComment(poll.jdbcProperty)}})</#if>:
 * every {@code modux.poll.interval} (one minute by default) it reads all the rows, upserts them by
 * their {@code id} and drops the ones that are gone. Columns match the read model's fields by name,
 * ignoring case and underscores ({@code precio_unitario} is {@code precioUnitario}).
 */
@Configuration
@EnableScheduling
@RequiredArgsConstructor
public class ${className} {

    private static final Logger log = LoggerFactory.getLogger(${className}.class);

    final ${readModel.className}EntityRepository repository;
<#list mappers as m>
    final ${m.mapperType} ${m.var};
</#list>

    /** When the source last answered (null until it does): what «data as of» shows. */
    private volatile java.time.LocalDateTime lastSuccess;
    /** Why the last attempt failed, or null when it did not. */
    private volatile String lastError;

    public java.time.LocalDateTime lastSuccess() {
        return lastSuccess;
    }

    public String lastError() {
        return lastError;
    }

<#if poll.kind == "api">
    @Value("${r"${"}${jstr(poll.urlProperty)}:${jstr(poll.defaultUrl)}${r"}"}")
    String baseUrl;
<#else>
    @Value("${r"${"}${jstr(poll.jdbcProperty)}:${r"}"}")
    String jdbcUrl;

    @Value("${r"${"}${jstr(poll.userProperty)}:${r"}"}")
    String jdbcUser;

    @Value("${r"${"}${jstr(poll.passwordProperty)}:${r"}"}")
    String jdbcPassword;
</#if>

    @Scheduled(initialDelayString = "${r"${modux.poll.initial-delay:PT5S}"}", fixedDelayString = "${r"${modux.poll.interval:PT60S}"}")
    public void poll() {
        List<Map<String, Object>> rows;
        try {
            rows = fetch();
        } catch (Exception e) {
            // the source is down: keep what we have, try again next time
            log.warn("${jstr(className)}: could not read the source: {}", e.toString());
            lastError = e.toString();
            return;
        }
        var seen = new HashSet<String>();
        for (var row : rows) {
<#if translate??>
            var said = ${translate?replace("$", "row")};
<#else>
            var said = row;
</#if>
            var id = Payloads.text(Payloads.get(said, "id"));
            if (id == null) continue;
            seen.add(id);
            var entity = repository.findById(id).orElseGet(${readModel.entityClassName}::new);
            entity.setId(id);
<#list fields as f>
<#if f.name != "id">
            entity.set${f.name?cap_first}<#if !f.basicType>Id</#if>(Payloads.${f.as}(Payloads.get(said, "${jstr(f.name)}")));
</#if>
</#list>
            repository.save(entity);
        }
        var gone = repository.findAll().stream().filter(e -> !seen.contains(e.getId())).toList();
        repository.deleteAll(gone);
        lastSuccess = java.time.LocalDateTime.now();
        lastError = null;
        log.debug("${jstr(className)}: {} rows, {} gone", rows.size(), gone.size());
    }

<#if poll.kind == "api">
    /** The rows the source answers: a JSON array, or an object carrying it as items/content/data. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetch() {
        var body = org.springframework.web.client.RestClient.create(baseUrl).get().uri("${jstr(poll.path)}").retrieve().body(Object.class);
        Object list = body;
        if (body instanceof Map<?, ?> map) {
            list = map.containsKey("items") ? map.get("items") : map.containsKey("content") ? map.get("content") : map.get("data");
        }
        var rows = new ArrayList<Map<String, Object>>();
        if (list instanceof List<?> items) {
            for (var item : items) if (item instanceof Map<?, ?> m) rows.add((Map<String, Object>) m);
        }
        return rows;
    }
<#else>
    /** Every row of the table, column by column. */
    private List<Map<String, Object>> fetch() throws java.sql.SQLException {
        if (jdbcUrl == null || jdbcUrl.isBlank()) throw new IllegalStateException("${jstr(poll.jdbcProperty)} is not set");
        var rows = new ArrayList<Map<String, Object>>();
        try (var connection = java.sql.DriverManager.getConnection(jdbcUrl, jdbcUser, jdbcPassword);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT * FROM ${jstr(poll.source)}")) {
            var meta = result.getMetaData();
            while (result.next()) {
                var row = new LinkedHashMap<String, Object>();
                for (int i = 1; i <= meta.getColumnCount(); i++) row.put(meta.getColumnLabel(i), result.getObject(i));
                rows.add(row);
            }
        }
        return rows;
    }
</#if>
}
