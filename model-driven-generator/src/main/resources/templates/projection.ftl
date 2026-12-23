package ${project.packageName}.${module.slug}.infra.in.projection;

<#assign hasReadModel = readModel??>
<#if hasReadModel>
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.entityClassName};
import ${project.packageName}.${module.slug}.infra.out.persistence.${readModel.className}EntityRepository;
</#if>
<#if enrichedHandlers?has_content>
import ${project.packageName}.${module.slug}.application.mappers.Payloads;
</#if>
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.function.Consumer;

@Configuration
@RequiredArgsConstructor
public class ${className} {

<#if hasReadModel>
    final ${readModel.className}EntityRepository repository;
</#if>
<#list mappers as m>
    final ${m.mapperType} ${m.var};
</#list>
<#if busIdentity!false>
    final org.springframework.core.env.Environment env;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(${className}.class);
</#if>

<#if enrichedHandlers?has_content>
<#list enrichedHandlers as handler>
    @Bean
    <#-- Qualified with the projection: two projections may handle the same event, and the
         function bean name must be unique in the shared application context. -->
    public Consumer<Message<String>> ${className?uncap_first}${handler.name?cap_first?replace("[^a-zA-Z0-9]","",'r')}() {
<#if busIdentity!false>
        var identities = new ${project.packageName}.${module.slug}.infra.in.async.MessageIdentity(env);
</#if>
        return message -> {
<#if busIdentity!false>
<#if handler.trustUnsigned!false>
            // its event comes from outside the system: unsigned
            if (identities.verify(message) == null) {
                log.warn("${jstr(className)}.${jstr(handler.name)}: an unsigned event from an external source");
            }
<#else>
            if (identities.verify(message) == null) {
                // not put on the bus by a service of this system (no valid signature): the read model is not touched
                log.error("${jstr(className)}.${jstr(handler.name)}: refused a message without a valid identity (topic {})",
                        message.getHeaders().get("kafka_receivedTopic"));
                // with a cause, so the binder can put it aside in the dead-letter topic; never retried (a bad signature never turns good)
                throw new org.springframework.messaging.MessagingException(message, "message without a valid identity",
                        new SecurityException("message without a valid identity"));
            }
</#if>
</#if>
            try {
<#if handler.idField?? || handler.matchedFields?has_content>
                var row = Payloads.row(message.getPayload());
<#if handler.translate??>
                var payload = ${handler.translate?replace("$", "row")};
<#else>
                var payload = row;
</#if>
</#if>
<#if handler.idField??>
                var id = Payloads.text(Payloads.get(payload, "${jstr(handler.idField)}"));
<#elseif handler.type == "Delete" || handler.type == "Update">
                String id = null; // TODO: payload model has no basic field to use as id
<#elseif !(appendOnly!false) && hasReadModel>
                // nothing in what arrives says which row it is: each one adds its own
                var id = java.util.UUID.randomUUID().toString();
</#if>
<#if handler.type == "Delete">
                if (id != null) repository.deleteById(id);
<#elseif hasReadModel>
<#if handler.type == "Create">
                var entity = new ${readModel.entityClassName}();
<#elseif handler.type == "Update">
                if (id == null) return;
                repository.findById(id).ifPresent(entity -> {
<#else>
<#if handler.idField??>
                var entity = id != null
                        ? repository.findById(id).orElseGet(${readModel.entityClassName}::new)
                        : new ${readModel.entityClassName}();
<#else>
                var entity = new ${readModel.entityClassName}();
</#if>
</#if>
                entity.setId(<#if appendOnly>java.util.UUID.randomUUID().toString()<#else>id</#if>);
<#if handler.matchedFields??>
<#list handler.matchedFields as f>
                entity.set${f.name?cap_first}<#if !f.basicType>Id</#if>(Payloads.${f.as}(Payloads.get(payload, "${jstr(f.name)}")));
</#list>
</#if>
<#if handler.unmatchedFields?? && handler.unmatchedFields?has_content>
                // TODO: read model has fields with no source in payload: <#list handler.unmatchedFields as u>${javaComment(u)}<#sep>, </#sep></#list>
</#if>
<#if handler.type == "Update">
                    repository.save(entity);
                });
<#else>
                repository.save(entity);
</#if>
<#else>
                // TODO: no ReadModel linked to this projection
</#if>
            } catch (Exception e) {
                throw new IllegalStateException("Error in ${jstr(className)}.${jstr(handler.name)}", e);
            }
        };
    }

</#list>
<#else>
    @Bean
    <#-- Named after the class + suffix: the bare projection name would collide with the
         @Configuration class's own default bean name. -->
    public Consumer<Message<String>> ${className?uncap_first}Consumer() {
        return message -> {
            // TODO: no handlers configured for this projection
        };
    }
</#if>
}
