package ${project.packageName}.${module.slug}.infra.in.async;

import ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')}.${usecase.className}Command;
import ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')}.${usecase.className}UseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import java.util.function.Consumer;

@Configuration
@RequiredArgsConstructor
public class ${usecase.className}Consumer {

    final ${usecase.className}UseCase useCase;
    final ObjectMapper objectMapper;
<#if busIdentity!false>
    final org.springframework.core.env.Environment env;
</#if>
    /** Bean Validation, when the application has a provider: the command is checked before it runs. */
    final org.springframework.beans.factory.ObjectProvider<jakarta.validation.Validator> validator;

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(${usecase.className}Consumer.class);

    @Bean
    public Consumer<Message<String>> ${usecase.className?uncap_first?replace("[^a-zA-Z0-9]","",'r')}() {
<#if busIdentity!false>
        var identities = new MessageIdentity(env);
</#if>
        return message -> {
<#if busIdentity!false>
            // a command by the bus runs as whoever sent it (signed by a service of the system), with
            // their own roles; one without a valid identity is refused, never run
            var signed = identities.verify(message);
            if (signed == null) {
                log.error("${usecase.className}Consumer: refused a message without a valid identity (topic {})",
                        message.getHeaders().get("kafka_receivedTopic"));
                // with a cause, so the binder can put it aside in the dead-letter topic; never retried (a bad signature never turns good)
                throw new org.springframework.messaging.MessagingException(message, "message without a valid identity",
                        new SecurityException("message without a valid identity"));
            }
</#if>
            var command = deserialize(message.getPayload());
            var violations = validator.getIfAvailable() == null ? java.util.Set.<jakarta.validation.ConstraintViolation<Object>>of()
                    : validator.getIfAvailable().validate((Object) command);
            if (!violations.isEmpty()) {
                log.error("${usecase.className}Consumer: refused an invalid command: {}", violations);
                throw new org.springframework.messaging.MessagingException(message, "invalid command");
            }
<#if busIdentity!false>
            var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
            context.setAuthentication(signed.asCaller());
            org.springframework.security.core.context.SecurityContextHolder.setContext(context);
            try {
                useCase.handle(command);
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
<#else>
            useCase.handle(command);
</#if>
        };
    }

    @SneakyThrows
    private ${usecase.className}Command deserialize(String payload) {
        return objectMapper.readValue(payload, ${usecase.className}Command.class);
    }

}
