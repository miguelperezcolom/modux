package ${project.packageName}.${module.slug}.infra.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
<#if counter??>
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
</#if>

public interface ${className}EntityRepository extends JpaRepository<${className}Entity, String> {
<#if counter??>

    /** The row, locked until the transaction ends: counters add to it one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ${jstr(className)}Entity r where r.id = :id")
    Optional<${className}Entity> findLockedById(@Param("id") String id);
<#if counter.days??>

    /** The rows of one key from {@code from} to {@code to}, both included, day by day. */
    List<${className}Entity> findAllBy<#list counter.keys as k>${k.Name}And</#list>${counter.days.Name}BetweenOrderBy${counter.days.Name}(<#list counter.keys as k>${k.type} ${k.name}, </#list>java.time.LocalDate from, java.time.LocalDate to);
<#elseif counter.keys?has_content>

    /** The row of one key. */
    Optional<${className}Entity> findFirstBy<#list counter.keys as k>${k.Name}<#sep>And</#sep></#list>(<#list counter.keys as k>${k.type} ${k.name}<#sep>, </#sep></#list>);
</#if>
</#if>
}
