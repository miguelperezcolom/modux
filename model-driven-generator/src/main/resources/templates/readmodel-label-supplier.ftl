package ${supplierPackage};

import io.mateu.uidl.interfaces.HttpRequest;
import io.mateu.uidl.interfaces.LookupLabelSupplier;
import ${queryService};
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** How a ${javaComment(aggregateName)} named by ${javaComment(fieldName)} reads: its ${javaComment(labelAccessor)}, from the ${javaComment(readModelName)} this context keeps. */
@Service("${jstr(beanPrefix)}IdLabelSupplier")
@RequiredArgsConstructor
public class ${className}IdLabelSupplier implements LookupLabelSupplier {

    final ${queryServiceSimple} queryService;

    @Override
    public String label(String fieldName, Object id, HttpRequest httpRequest) {
        if (id == null) return null;
<#if (rowRoles![])?has_content>
        // the names of restricted rows: only for whoever may read them
        if (!${project.packageName}.application.Forbidden.allows(<#list rowRoles as role>"${jstr(role)}"<#sep>, </#sep></#list>)) {
            return String.valueOf(id);
        }
</#if>
        return queryService.getById(String.valueOf(id))
                .map(row -> labelOf(row.id(), row.${labelAccessor}()))
                // not projected here (yet): the id is all there is to show
                .orElse(String.valueOf(id));
    }

    static String labelOf(String id, Object label) {
        return label == null || String.valueOf(label).isBlank() ? id : String.valueOf(label);
    }
}
