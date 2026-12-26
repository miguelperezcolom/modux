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
        // not projected here (yet): the id is all there is to show
        return ${rowNames}.nameOf(id, key -> queryService.getById(key).map(row -> row.${labelAccessor}()).orElse(null)<#list rowRoles![] as role>, "${jstr(role)}"</#list>);
    }
}
