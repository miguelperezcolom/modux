package ${project.packageName}.${module.slug}.application.mappers.dto;

/** Mapping DTO for the ${javaComment(model.name)} model — a self-contained record used by the generated mappers. */
public record ${className}(<#list components as c>
        ${c.type} ${c.name}<#sep>,</#sep></#list>) {}
