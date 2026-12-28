<#-- something that refers to others and has no identifier of its own (a loan) is told apart by what it refers to and when -->
<#assign shownFields = aggregate.fields?filter(f -> (f.searchable || f.visible) && f.name != "id" && f.type == "Wrapper")>
<#assign named = aggregate.fields?filter(f -> f.identifier!false)?has_content || aggregate.fields?filter(f -> ["name", "nombre", "title", "titulo", "code", "codigo", "number", "numero"]?seq_contains(f.name?lower_case))?has_content>
<#assign references = shownFields?filter(f -> (rowLookups!{})[f.name]??)>
<#assign tellingFields = []>
<#if !named && references?has_content>
    <#assign texts = shownFields?filter(f -> !(rowLookups!{})[f.name]?? && !(f.isEnum!false) && f.primitiveType == "string")>
    <#assign dates = shownFields?filter(f -> f.primitiveType == "date" || f.primitiveType == "datetime")>
    <#assign tellingFields = references + texts[0..*1] + dates[0..*1]>
</#if>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.in.ui.suppliers;

import io.mateu.uidl.data.ListingData;
import io.mateu.uidl.data.Option;
import io.mateu.uidl.data.Page;
import io.mateu.uidl.data.Pageable;
import io.mateu.uidl.interfaces.LookupOptionsSupplier;
import io.mateu.uidl.interfaces.HttpRequest;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.${aggregate.name}QueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ${aggregate.name}IdOptionsSupplier implements LookupOptionsSupplier {

    final ${aggregate.name}QueryService queryService;

    @Override
    public ListingData<Option> search(String fieldName, String searchText, Pageable pageable, HttpRequest httpRequest) {
        // the names of restricted rows: no choices for whoever may not read them
        if (!${project.packageName}.application.RowNames.mayRead(<#list aggregate.queryRoles![] as role>"${jstr(role)}"<#sep>, </#sep></#list>)) {
            return new ListingData<>(new Page<>(searchText, 0, 0, 0, java.util.List.of()));
        }
        var found = queryService.findAll(searchText, null, pageable);
        return new ListingData<>(new Page<>(
                searchText,
                found.page().pageSize(),
                found.page().pageNumber(),
                found.page().totalElements(),
                found.page().content().stream()
                        <#if tellingFields?has_content>
                        .map(row -> new Option(row.id(), String.join(" · ", java.util.stream.Stream.of(
                                <#list tellingFields as f>row.${f.name}()<#sep>, </#sep></#list>)
                                .filter(text -> text != null && !text.isBlank()).toList())))
<#else>
                        .map(row -> new Option(row.id(), ${project.packageName}.application.RowNames.nameOf(row.id(), queryService::getLabel)))
</#if>
                        .toList()));
    }

}
