package ${project.packageName}.${module.slug}.infra.in.projection;

import ${project.packageName}.${module.slug}.application.mappers.Payloads;
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.entityClassName};
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.className}EntityRepository;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

/**
 * The ${readModel.name} read model follows the ${poll.source} table of ${poll.system}: every change of a row, captured from
 * the log of its database (Debezium, topic {@code ${poll.topic}}), is applied by its {@code id}; the first
 * time, the rows that were already there. Columns match the read model's fields by name, ignoring case
 * and underscores ({@code precio_unitario} is {@code precioUnitario})<#if translate??>, after what its mapping says</#if>. A change that arrives twice
 * changes nothing, and a long column that did not change, which the log does not have, is left as it was.
 */
@Configuration
@RequiredArgsConstructor
public class ${className} {

    final ${readModel.className}EntityRepository repository;
<#list mappers as m>
    final ${m.mapperType} ${m.var};
</#list>

    @Bean
    public Consumer<Message<String>> ${className?uncap_first}Changes() {
        // unsigned by nature: a table's change feed (Debezium) cannot carry the system's signature, so who
        // may write to its topics is the broker's to restrict (ACLs)
        return message -> {
            try {
                apply(Payloads.change(message.getPayload(), ${poll.kindField!"null"}, ${poll.atField!"null"}));
            } catch (Exception e) {
                // thrown on: it is tried again, and then kept apart in ${poll.topic}.dlq.*: never skipped in silence
                throw new IllegalStateException("${className}: a change of ${poll.source} could not be applied", e);
            }
        };
    }

    void apply(Payloads.Change change) {
        var row = <#if translate??>${translate?replace("$", "change.row()")}<#else>change.row()</#if>;
        var id = Payloads.text(Payloads.get(row, "id"));
        if (id == null) throw new IllegalArgumentException("${poll.source} has nothing that gives the id to tell its rows apart");
        if (change.deleted()) {
            repository.findById(id).ifPresent(repository::delete);
            return;
        }
        var entity = repository.findById(id).orElseGet(${readModel.entityClassName}::new);
        entity.setId(id);
<#list fields as f>
<#if f.name != "id">
        <#if f.knows??>if (change.knows(${f.knows})) </#if>entity.set${f.name?cap_first}<#if !f.basicType>Id</#if>(Payloads.${f.as}(Payloads.get(row, "${f.name}")));
</#if>
</#list>
        repository.save(entity);
    }
}
