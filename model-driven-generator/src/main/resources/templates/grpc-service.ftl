package ${project.packageName}.${module.slug}.infra.in.grpc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.util.JsonFormat;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import ${grpc.javaPackage}.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The gRPC border of ${javaComment(module.name)} (contract: src/main/proto/${javaComment(module.slug)}.proto): each rpc runs
 * the same use case as its REST endpoint. Request and reply cross to the command and the result
 * through their JSON form, so the mapping follows the models without hand-written code. Like the
 * use cases' REST endpoints, it needs a signed-in caller unless the use case is declared public
 * (GrpcSecurityInterceptor, when the model declares roles or an identity provider).
 */
@Service
@RequiredArgsConstructor
public class ${grpc.serviceName}GrpcEndpoint extends ${grpc.serviceName}Grpc.${grpc.serviceName}ImplBase {

    private static final JsonFormat.Printer PRINTER = JsonFormat.printer().preservingProtoFieldNames();
    private static final JsonFormat.Parser PARSER = JsonFormat.parser().ignoringUnknownFields();

    final ObjectMapper mapper;
<#list rpcs as rpc>
    final ${project.packageName}.${module.slug}.application.usecases.${rpc.slug}.${rpc.className}UseCase ${rpc.className?uncap_first};
</#list>
<#list rpcs as rpc>

    @Override
    public void ${rpc.method?uncap_first}(${rpc.request} request, StreamObserver<${rpc.reply}> replies) {
        try {
            var command = mapper.readValue(PRINTER.print(request),
                    ${project.packageName}.${module.slug}.application.usecases.${rpc.slug}.${rpc.className}Command.class);
            var reply = ${rpc.reply}.newBuilder();
<#if rpc.hasOutput>
            PARSER.merge(mapper.writeValueAsString(${rpc.className?uncap_first}.handle(command)), reply);
<#else>
            ${rpc.className?uncap_first}.handle(command);
</#if>
            replies.onNext(reply.build());
            replies.onCompleted();
        } catch (IllegalArgumentException | jakarta.validation.ConstraintViolationException
                 | com.fasterxml.jackson.core.JsonProcessingException
                 | com.google.protobuf.InvalidProtocolBufferException e) {
            replies.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).withCause(e).asRuntimeException());
        } catch (org.springframework.security.access.AccessDeniedException e) {
            replies.onError(Status.PERMISSION_DENIED.withDescription(e.getMessage()).asRuntimeException());
        } catch (RuntimeException e) {
            replies.onError(Status.INTERNAL.withDescription(e.getMessage()).withCause(e).asRuntimeException());
        }
    }
</#list>
}
