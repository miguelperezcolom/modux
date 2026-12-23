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
<#if (aggregate.queryRoles![])?has_content>
        // the names of restricted rows: only for whoever may read them
        if (!${project.packageName}.application.Forbidden.allows(<#list aggregate.queryRoles as role>"${jstr(role)}"<#sep>, </#sep></#list>)) {
            return new ListingData<>(new Page<>(searchText, 0, 0, 0, java.util.List.of()));
        }
</#if>
        var found = queryService.findAll(searchText, null, pageable);
        return new ListingData<>(new Page<>(
                searchText,
                found.page().pageSize(),
                found.page().pageNumber(),
                found.page().totalElements(),
                found.page().content().stream()
                        .map(row -> new Option(row.id(), queryService.getLabel(row.id())))
                        .toList()));
    }

}
