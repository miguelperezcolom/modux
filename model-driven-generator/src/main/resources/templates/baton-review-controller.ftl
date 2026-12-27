package ${project.packageName}.${module.slug}.infra.in.rest;

import ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')}.${usecase.className}Command;
import ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')}.${usecase.className}UseCase;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import java.util.UUID;

@RestController
@lombok.RequiredArgsConstructor
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole(${jstr(usecase.allowedRoles?map(r -> "'" + r + "'")?join(", "))})")
public class ${usecase.className}ReviewController {
    private static final String PATH = "${jstr(reviewPath)}";
    // a path variable of the command's own route is plain text here
    private static final String REVIEW = "/modux-review${jstr((reviewPath + proposals?remove_beginning("/proposals"))?replace("[{}]", "", "r"))}";
    private static final String OP = "${jstr(usecase.id)}";
    private static final String VERSION = "${jstr(usecase.guardedVersion)}";
    private static final String ROLE = <#if approvalRole??>"${jstr(approvalRole)}"<#else>null</#if>;
    private final BatonReview reviews;
    private final ${usecase.className}UseCase useCase;

    @PostMapping(PATH + "${proposals}")
    public ResponseEntity<Map<String,String>> propose(@jakarta.validation.Valid @RequestBody ${usecase.className}Command command) {
        UUID id = reviews.propose(OP, VERSION, ROLE, command);
        return ResponseEntity.accepted().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(Map.of("status", "PENDING_HUMAN_REVIEW", "reviewPath", REVIEW + "/" + id));
    }

    @GetMapping(REVIEW + "/{reviewId}")
    public ResponseEntity<String> show(@PathVariable("reviewId") UUID id) {
        return reviews.review(id, OP, VERSION, ROLE, ${usecase.className}Command.class, "view", null);
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<String> unavailable(org.springframework.web.server.ResponseStatusException ex,
                                              jakarta.servlet.http.HttpServletRequest request) {
        if (!request.getRequestURI().startsWith(request.getContextPath()+"/modux-review/")) {
            return ResponseEntity.status(ex.getStatusCode()).build();
        }
        return BatonReview.unavailable(ex.getStatusCode());
    }

    @PostMapping(REVIEW + "/{reviewId}")
    public ResponseEntity<String> decide(@PathVariable("reviewId") UUID id, @RequestParam String decision) {
        if (!java.util.Set.of("approve","reject").contains(decision))
            return ResponseEntity.badRequest().build();
        return reviews.review(id, OP, VERSION, ROLE, ${usecase.className}Command.class, decision, useCase::handle);
    }
}
