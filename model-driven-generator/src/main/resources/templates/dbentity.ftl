<#-- the column of a field: the same snake_case the migrations write (corrigeA → col_corrige_a) -->
<#function col name><#return ("col_" + name)?replace("([a-z0-9])([A-Z])", "$1_$2", "r")?lower_case></#function>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>

<#assign hasDate = false><#assign hasTime = false><#assign hasDateTime = false><#assign hasBigDecimal = false><#list safeFields as field><#if field.type == "Wrapper"><#if field.primitiveType == "date"><#assign hasDate = true></#if><#if field.primitiveType == "time"><#assign hasTime = true></#if><#if field.primitiveType == "datetime"><#assign hasDateTime = true></#if><#if field.primitiveType == "decimal"><#assign hasBigDecimal = true></#if></#if></#list>
<#if hasDate>import java.time.LocalDate;
</#if><#if hasTime>import java.time.LocalTime;
</#if><#if hasDateTime>import java.time.LocalDateTime;
</#if><#if hasBigDecimal>import java.math.BigDecimal;
</#if>
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
<#if (aggregate.childCollections![])?has_content>
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderColumn;
import lombok.Setter;
</#if>

@Entity
@Table(name = "${jstr(aggregate.tableName)}"<#if (aggregate.uniqueKeyFinders![])?has_content>, uniqueConstraints = {
<#list aggregate.uniqueKeyFinders as key>
        @jakarta.persistence.UniqueConstraint(name = "${jstr(key.indexName)}", columnNames = {<#list key.columns as c>"${jstr(c)}"<#sep>, </#sep></#list>})<#sep>,</#sep>
</#list>
}</#if>)
@AllArgsConstructor
@NoArgsConstructor
@Getter
public class ${aggregate.name}Entity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "${jstr(aggregate.name?lower_case)}_seq_gen")
    @SequenceGenerator(
            name = "${jstr(aggregate.name?lower_case)}_seq_gen",
            sequenceName = "${jstr(aggregate.name?lower_case)}_sequence",
            allocationSize = 1
    )
    Long id;

<#list safeFields as field>
    <#-- what the system works out is written on the row too -->
    <#if ((aggregate.computedFields![]) + (aggregate.numbers![]))?map(c -> c.name)?seq_contains(field.name)>
    @lombok.Setter
    </#if>
    <#if field.children!false>
    /** The rows of «${javaComment(field.name)}»: a child table, written, ordered and deleted with this row. */
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "parent_id", nullable = false)
    @OrderColumn(name = "line_no")
    @Setter
    java.util.List<${field.childClass}> ${field.name} = new java.util.ArrayList<>();
    <#elseif field.type == "Entity">
    @Column(name = "${jstr(col(field.name))}_id")
    String ${field.name}Id;
    <#elseif field.type == "ValueObject">
    @Column(name = "${jstr(col(field.name))}")
    String ${field.name};
    <#else>
        <#if field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json">
<#if field.content??>    @lombok.Setter
</#if>    @Column(name = "${jstr(col(field.name))}"<#if field.maxLength??>, length = ${field.maxLength?c}</#if>)
    String ${field.name};
        <#elseif field.primitiveType == "integer">
    @Column(name = "${jstr(col(field.name))}")
    Integer ${field.name};
        <#elseif field.primitiveType == "decimal">
    @Column(name = "${jstr(col(field.name))}")
    BigDecimal ${field.name};
        <#elseif field.primitiveType == "bool">
    @Column(name = "${jstr(col(field.name))}")
    Boolean ${field.name};
        <#elseif field.primitiveType == "date">
    @Column(name = "${jstr(col(field.name))}")
    LocalDate ${field.name};
        <#elseif field.primitiveType == "time">
    @Column(name = "${jstr(col(field.name))}")
    LocalTime ${field.name};
        <#elseif field.primitiveType == "datetime">
    @Column(name = "${jstr(col(field.name))}")
    LocalDateTime ${field.name};
        <#else>
    @Column(name = "${jstr(col(field.name))}")
    String ${field.name};
        </#if>
    </#if>
</#list>
<#if aggregate.scope??>
<#if !aggregate.scope.declared>

    /** The ${javaComment(aggregate.scope.label)} this row belongs to: stamped when it is created, never changed. */
    @Column(name = "${jstr(aggregate.scope.column)}")
    String ${aggregate.scope.field};
</#if>

    /** The scope (${javaComment(aggregate.scope.label)}) this row belongs to. */
    public String scope() {
        return ${aggregate.scope.field} == null ? null : String.valueOf(${aggregate.scope.field});
    }

    /** Stamps the row's scope: the persistence adapter does it, from the caller's, never a form. */
    public void assignScope(String scope) {
        this.${aggregate.scope.field} = scope;
    }
</#if>
<#if aggregate.versioned!false>

    /** Optimistic locking: an edit made on a stale copy fails instead of overwriting a newer one. */
    @jakarta.persistence.Version
    @Column(name = "row_version")
    Long version;
</#if>

}
