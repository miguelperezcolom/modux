<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${pkg}.infra.out.persistence;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One row of ${javaComment(aggregate.name)}'s «${javaComment(child.field)}» collection: a child table with a foreign key to
 * ${javaComment(aggregate.tableName)}, written and deleted with its aggregate (${javaComment(aggregate.name)}Entity owns the
 * rows) and queried on its own by ${javaComment(child.name)}DBQueryService. The domain, the commands and the form
 * see the collection as JSON; {@link #fromJson} and {@link #toJson} convert between the two.
 */
@Entity
@Table(name = "${jstr(child.table)}")
@NoArgsConstructor
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class ${child.className} {

    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "${jstr(child.table)}_seq_gen")
    @SequenceGenerator(name = "${jstr(child.table)}_seq_gen", sequenceName = "${jstr(child.table)}_sequence", allocationSize = 1)
    @JsonIgnore
    Long id;

    /** The aggregate the row belongs to (written by ${javaComment(aggregate.name)}Entity's join column). */
    @Column(name = "parent_id", insertable = false, updatable = false)
    @JsonIgnore
    Long parentId;

    /** The row's position in the collection (written by ${javaComment(aggregate.name)}Entity's order column). */
    @Column(name = "line_no", insertable = false, updatable = false)
    @JsonIgnore
    Integer lineNo;

<#list child.columns as c>
    @Column(name = "${jstr(c.columnName)}")
    ${c.javaType} ${c.name};

</#list>
    /** The rows a JSON array holds (what the domain and the form's inline grid carry). */
    public static List<${child.className}> fromJson(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(JSON.readValue(json,
                    JSON.getTypeFactory().constructCollectionType(List.class, ${child.className}.class)));
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid ${jstr(child.field)} rows: " + e.getMessage(), e);
        }
    }

    /** The rows as a JSON array, in their order. */
    public static String toJson(List<${child.className}> rows) {
        try {
            return JSON.writeValueAsString(rows != null ? rows : List.of());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot write the ${jstr(child.field)} rows", e);
        }
    }
}
