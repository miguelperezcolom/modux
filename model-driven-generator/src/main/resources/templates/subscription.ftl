<#assign calls = (enrichedActions![])?filter(a -> a.type == "CallUseCase" && a.useCaseClassName??)>
<#assign guarded = subscription.idempotencyEnabled || ordering??>
package ${project.packageName}.${module.slug}.infra.in.async;

<#list calls as action>
import ${project.packageName}.${module.slug}.application.usecases.${action.useCaseSlug}.${action.useCaseClassName};
import ${project.packageName}.${module.slug}.application.usecases.${action.useCaseSlug}.${action.commandClassName};
</#list>
import ${project.packageName}.${module.slug}.application.mappers.Payloads;
<#if guarded>
import ${project.packageName}.${module.slug}.infra.out.inbox.Inbox;
</#if>
<#if waits!false>
import ${project.packageName}.${module.slug}.infra.in.arrival.Arrivals;
</#if>
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import lombok.RequiredArgsConstructor;

import java.util.function.Consumer;

/**
 * ${javaComment(subscription.name)}<#if table??>: every change of the table ${javaComment(table.name)} of ${javaComment(table.system)}, captured from the log of its database (Debezium)</#if>.
<#if guarded>
 *
 * <p>What it does and the note that it was done are one transaction (see {@link Inbox}): a message that comes again is done once.
</#if>
 */
@Configuration
@RequiredArgsConstructor
public class ${subscription.name?cap_first}Subscription {
<#if table?? || busIdentity!false>

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(${subscription.name?cap_first}Subscription.class);
</#if>
<#if ordering??>

    /** In what order: ${ordering.said}. */
    static final Inbox.Order ORDER = new Inbox.Order(${ordering.startsAt}, ${ordering.waitSeconds});
</#if>

<#list calls as action>
    final ${action.useCaseClassName} ${action.useCaseFieldName};
</#list>
<#list enrichedActions?filter(a -> a.sagaClass??) as action>
    final ${project.packageName}.${module.slug}.application.sagas.${action.sagaClass} ${action.sagaClass?uncap_first};
</#list>
<#if enrichedActions?filter(a -> a.copy??)?has_content>
    /** <#list enrichedActions?filter(a -> a.copy??) as action>${action.copy.aggregate}<#sep> and </#sep></#list>, as long as it is kept there. */
    final ${project.packageName}.${module.slug}.application.out.Takeover takeover;
</#if>
<#list mappers as m>
    final ${m.mapperType} ${m.var};
</#list>
<#if avro!false>
    /** Avro or JSON on the wire: the payload as JSON either way. */
    final ${project.packageName}.${module.slug}.infra.avro.EventPayloads eventPayloads;
</#if>
<#if guarded>
    final Inbox inbox;
</#if>
<#if waits!false>
    final Arrivals arrivals;
</#if>
<#if busIdentity!false>
    final org.springframework.core.env.Environment env;
</#if>

    @Bean
    public Consumer<Message<<#if avro!false>byte[]<#else>String</#if>>> ${subscription.name?uncap_first}() {
<#if busIdentity!false>
        var identities = new MessageIdentity(env);
</#if>
        return message -> {
<#if busIdentity!false>
        var signed = identities.verify(message);
<#if trustUnsigned!false>
        // ${(subscription.sourceService!"")?replace("[^A-Za-z0-9 ._-]", "", "r")} is not a service of this system: its events come unsigned
        if (signed == null) {
            log.warn("${jstr(subscription.name?cap_first)}Subscription: an unsigned event from an external source, run as the system");
            signed = MessageIdentity.Signed.nobody();
        }
<#else>
        if (signed == null) {
            // not put on the bus by a service of this system (no valid signature): never run
            log.error("${jstr(subscription.name?cap_first)}Subscription: refused a message without a valid identity (topic {})",
                    message.getHeaders().get("kafka_receivedTopic"));
            // with a cause, so the binder can put it aside in the dead-letter topic; never retried (a bad signature never turns good)
            throw new org.springframework.messaging.MessagingException(message, "message without a valid identity",
                    new SecurityException("message without a valid identity"));
        }
</#if>
        final var verified = signed;
        asSystemAs(verified.asSystemFor("${jstr(project.systemUser!"sistema")}"), () -> {
<#else>
        asSystem(() -> {
</#if>
            var payload = <#if avro!false>eventPayloads.json(message.getPayload())<#else>message.getPayload()</#if>;
<#if table?? && (ordering?? || keyField?? || !enrichedActions?filter(a -> a.copy??)?has_content)>
            var change = Payloads.change(payload, null, null);
<#if !subscription.includeExisting && !enrichedActions?filter(a -> a.copy??)?has_content>
            // it was already there the first time the table was read: it is not news
            if (change.existing()) return;
</#if>
<#if !table.kindField?? && !enrichedActions?filter(a -> a.copy??)?has_content>
            // nothing in its model says what happened to the row: only what is there now is told
            if (change.deleted()) return;
</#if>
<#if !enrichedActions?filter(a -> a.copy??)?has_content>
            if (!change.knows()) {
                log.warn("A change of ${jstr(table.name)} came without the long columns that did not change ({}); to receive them: ALTER TABLE ${jstr(table.name)} REPLICA IDENTITY FULL", change.missing());
            }
</#if>
</#if>
<#if ordering?? || keyField??>
            var row = <#if table??>change.row()<#else>Payloads.row(payload)</#if>;
</#if>
<#if guarded>
<#if keyField??>
            // the same event, however many times it is sent
            var said = Payloads.get(row, ${keyField}) != null ? Payloads.get(row, ${keyField}) : message.getHeaders().get(${keyField});
            var id = Inbox.dedupKey(message, said);
<#else>
<#if busIdentity!false>
            // a signed message is done once per message id, however often it is delivered (redelivered,
            // reprocessed, or put on the bus again by someone who copied it); two events that say the
            // same carry two ids, and both are done (4 → 3 → 4)
            var id = verified.messageId() != null ? Inbox.hashOf("message:" + verified.messageId()) : Inbox.dedupKey(message);
<#else>
            // the same delivery: two events may say the same, and both are to be done (4 → 3 → 4)
            var id = Inbox.dedupKey(message);
</#if>
</#if>
</#if>
<#if ordering??>
            var key = Payloads.text(Payloads.get(row, ${ordering.keyField}));
            var number = Payloads.number(Payloads.get(row, ${ordering.sequenceField}));
            if (key == null || number == null) throw new IllegalArgumentException("It came without " + ${ordering.keyField} + " or " + ${ordering.sequenceField} + ": its order cannot be known");
            inbox.inOrder("${jstr(subscription.name)}", ORDER, id, key, number, payload, this::handle);
<#elseif guarded>
            inbox.once("${jstr(subscription.name)}", id, payload, this::handle);
<#else>
            handle(payload);
</#if>
        });
        };
    }
<#if ordering?? && ordering.startsAt != "null">

    /** What was waiting for something that has arrived, or that is not waited for any longer. */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "${r"${modux.inbox.check-ms:1000}"}")
    void onTime() {
        asSystem(() -> inbox.onTime("${jstr(subscription.name)}", ORDER, <#if waits!false>until -> arrivals.readUntil(until, "${subscription.name?uncap_first}")<#else>until -> true</#if>, this::handle));
    }
</#if>

    void handle(String payload) {
<#assign work>
<#if filter??>
        if (!Payloads.holds(${filter}, row)) return;
</#if>
<#list enrichedActions![] as action>
<#if action.type == "CallUseCase" && action.commandClassName??>
<#assign from = "row">
<#if action.translate??>
<#assign from = "row" + action?counter>
        var ${from} = ${action.translate?replace("$", "row")};
</#if>
        ${action.useCaseFieldName}.handle(new ${action.commandClassName}(<#if action.commandFields??><#list action.commandFields as f>
                Payloads.${f.as}(Payloads.get(${from}, "${f.name}"))<#sep>,</#sep></#list><#else>Payloads.number(Payloads.get(${from}, "id"))</#if>));
<#if action.unmatchedFields?has_content>
        // TODO: command has fields with no source in payload: <#list action.unmatchedFields as u>${u}<#sep>, </#sep></#list>
</#if>
<#elseif action.copy??>
        takeover.copy("${action.copy.aggregate}").told(<#if table??>Payloads.change(payload, ${table.kindField!"null"}, ${table.atField!"null"})<#else>new Payloads.Change(row, "UPDATED", null, java.util.Set.of())</#if>);
<#elseif action.type == "StartSaga" && action.sagaClass??>
        ${action.sagaClass?uncap_first}.execute(payload);
<#elseif action.type == "StartSaga">
        // TODO: «${action.name}» starts a saga this context does not have
<#elseif action.type == "UpdateProjection">
        // the projection of «${action.name}» listens to the event itself
<#else>
        // TODO: custom action "${action.name}"
</#if>
</#list>
</#assign>
<#if work?matches(".*\\brow\\b.*", "s")>
<#if table??>
        var row = Payloads.change(payload, ${table.kindField!"null"}, ${table.atField!"null"}).row();
<#else>
        var row = Payloads.row(payload);
</#if>
</#if>
${work}    }

    /**
     * The work acts as the system — role SYSTEM (or SISTEMA: both name it) — on behalf of whoever
     * caused the event when its signature says so (that name is what its history records), else as
     * user «${javaComment(project.systemUser!"sistema")}». A use case lets it in by listing that role among its roles
     * (explicit permissions).
     */
    static void asSystem(Runnable work) {
        asSystemAs(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                "${jstr(project.systemUser!"sistema")}", null, java.util.List.of(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SYSTEM"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SISTEMA"))), work);
    }

    static void asSystemAs(org.springframework.security.core.Authentication authentication, Runnable work) {
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try {
            work.run();
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }
}
