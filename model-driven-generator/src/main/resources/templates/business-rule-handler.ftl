<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.infra.in.rest;

import ${project.packageName}.application.BusinessRuleException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Translates a rejected business rule to its HTTP answer, with the rule's message. */
@RestControllerAdvice
public class BusinessRuleExceptionHandler {

    @ExceptionHandler(BusinessRuleException.class)
    public ProblemDetail rejected(BusinessRuleException e) {
        var status = switch (e.kind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
        };
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    /** A request body that breaks the model's validations (@Valid at the REST border): 400, field by field. */
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ProblemDetail invalidBody(org.springframework.web.bind.MethodArgumentNotValidException e) {
        var detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .sorted()
                .collect(java.util.stream.Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail.isEmpty() ? "<#if uiEs>Petición no válida<#else>Invalid request</#if>" : detail);
    }

    /** A command that breaks the model's validations however it reached the use case (@Validated): 400. */
    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ProblemDetail invalidCommand(jakarta.validation.ConstraintViolationException e) {
        var detail = e.getConstraintViolations().stream()
                .map(v -> {
                    var path = String.valueOf(v.getPropertyPath());
                    // handle.command.nombre → nombre
                    return path.substring(path.lastIndexOf('.') + 1) + ": " + v.getMessage();
                })
                .sorted()
                .collect(java.util.stream.Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail.isEmpty() ? "<#if uiEs>Petición no válida<#else>Invalid request</#if>" : detail);
    }

    /** Two saves raced on the same version (optimistic locking): the later one loses. */
    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    public ProblemDetail stale(org.springframework.dao.OptimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "<#if uiEs>Alguien lo ha cambiado mientras lo editabas: vuelve a cargarlo<#else>It was changed by someone else while you were editing it: reload it</#if>");
    }

    /** What the database refuses: a repeated unique key is a conflict; for the rest, its SQL stays in the log. */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ProblemDetail refused(org.springframework.dao.DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            // JPA reports a repeated key without saying so: only the SQL state tells it
            if (cause instanceof org.springframework.dao.DuplicateKeyException
                    || cause instanceof java.sql.SQLException sql && "23505".equals(sql.getSQLState())) {
                return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "<#if uiEs>Ya existe<#else>It already exists</#if>");
            }
        }
        org.slf4j.LoggerFactory.getLogger(BusinessRuleExceptionHandler.class).error("The database refused the change", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "<#if uiEs>No se ha podido guardar<#else>It could not be saved</#if>");
    }
}
