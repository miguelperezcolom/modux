package ${project.packageName}.${module.slug}.infra.in.rest;

import io.mateu.uidl.data.ListingData;
import io.mateu.uidl.data.Page;
import io.mateu.uidl.data.Pageable;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** The operations of the "${javaComment(api.name)}" API this context serves. Regenerated from the model — do not edit. */
@RestController("${jstr(api.bean)}")
@RequiredArgsConstructor
public class ${api.className}Controller {

<#list services as type, field>
    final ${type} ${field};
</#list>
<#if api.sunset?has_content>

    /** This version is going away: every answer says when. */
    @ModelAttribute
    void announceSunset(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Sunset", "${jstr(api.sunset)}");
    }
</#if>
<#list operations as op>

    @${op.method?lower_case?cap_first}Mapping("${jstr(op.path)}")
<#if op.roles?has_content>
<#if localPermissions>
    ${guard(op.roles, project.packageName)}
<#else>
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole(${jstr(op.roles?map(r -> "'" + r + "'")?join(", "))})")
</#if>
</#if>
<#if op.kind == "useCase">
<#if op.trio == "create">
    public ResponseEntity<String> ${op.name}(@jakarta.validation.Valid @RequestBody ${op.command} command) {
        return ResponseEntity.ok(${op.field}.handle(command));
    }
<#elseif op.trio == "update">
    public ResponseEntity<Void> ${op.name}(@PathVariable("id") String id, @jakarta.validation.Valid @RequestBody ${op.command} command) {
        ${op.field}.handle(command.withId(id));
        return ResponseEntity.ok().build();
    }
<#elseif op.trio == "delete">
    public ResponseEntity<Void> ${op.name}(@PathVariable("id") String id) {
        ${op.field}.handle(new ${op.command}(id));
        return ResponseEntity.ok().build();
    }
<#else>
<#-- without a body, what is asked comes in the address -->
<#assign from = ["GET", "DELETE"]?seq_contains(op.method)?then("@ModelAttribute", "@RequestBody")>
    public ResponseEntity<${op.result!"Void"}> ${op.name}(@jakarta.validation.Valid ${from} ${op.command} command,
            @PathVariable java.util.Map<String, String> address<#if op.method == "GET">,
            @RequestHeader(value = "Sec-Fetch-Site", required = false) String site</#if>) {
<#if op.method == "GET">
        // a use case reached by GET runs on a plain link: never one another site's page makes the browser follow
        if (site != null && !"same-origin".equals(site) && !"none".equals(site)) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).build();
        }
</#if>
        // the record the address names is the one the use case works on
        if (!sameRecord(command, address)) {
            return ResponseEntity.badRequest().build();
        }
<#if op.result??>
        return ResponseEntity.ok(${op.field}.handle(command));
<#else>
        ${op.field}.handle(command);
        return ResponseEntity.ok().build();
</#if>
    }
</#if>
<#elseif op.cardinality == "Single">
<#assign answer = (op.source == "readModel")?then(op.row, op.dto!"")>
    public ResponseEntity<${answer}> ${op.name}(<#if op.path?contains("{id}")>@PathVariable("id")<#else>@RequestParam("id")</#if> String id) {
        return ResponseEntity.ok(${op.field}.getById(id)<#list op.filters![] as f>
                .filter(row -> "${f.value?j_string}".equals(String.valueOf(row.${f.accessor}())))</#list>
                .orElseThrow(() -> ${project.packageName}.application.BusinessRuleException.notFound(id + " does not exist")));
    }
<#else>
<#assign paged = op.cardinality == "Page">
    public ResponseEntity<${paged?then("ListingData", "List")}<${op.row}>> ${op.name}(
            @RequestParam(name = "search", required = false) String search<#if paged>,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size</#if>) {
<#if op.source == "aggregate">
<#if paged>
        return ResponseEntity.ok(${op.field}.findAll(search, null, new Pageable(page, size, List.of())));
<#else>
        return ResponseEntity.ok(${op.field}.findAll(search, null, new Pageable(0, Integer.MAX_VALUE, List.of())).page().content());
</#if>
<#else>
<#if op.search??>
        var rows = ${op.field}.${op.search}(search).stream()
<#else>
        var text = search == null ? "" : search.toLowerCase(java.util.Locale.ROOT);
        var rows = ${op.field}.findAll().stream()
</#if>
<#list op.filters as f>
                .filter(row -> "${f.value?j_string}".equals(String.valueOf(row.${f.accessor}())))
</#list>
<#if !op.search??>
                .filter(row -> row.toString().toLowerCase(java.util.Locale.ROOT).contains(text))
</#if>
                .toList();
<#if paged>
        return ResponseEntity.ok(new ListingData<>(new Page<>(search, size, page, rows.size(),
                rows.stream().skip((long) page * size).limit(size).toList())));
<#else>
        return ResponseEntity.ok(rows);
</#if>
</#if>
    }
</#if>
</#list>

<#if operations?filter(o -> o.kind == "useCase" && !["create", "update", "delete"]?seq_contains(o.trio!""))?has_content>
    /** Whether each value the address carries ({id}) is the one the command says, where the command says one. */
    private static boolean sameRecord(Object command, java.util.Map<String, String> address) {
        if (command == null || address == null || address.isEmpty() || !command.getClass().isRecord()) {
            return true;
        }
        for (var component : command.getClass().getRecordComponents()) {
            if (!address.containsKey(component.getName())) {
                continue;
            }
            try {
                var value = component.getAccessor().invoke(command);
                if (value != null && !String.valueOf(value).equals(address.get(component.getName()))) {
                    return false;
                }
            } catch (ReflectiveOperationException e) {
                return false;
            }
        }
        return true;
    }
</#if>
}
