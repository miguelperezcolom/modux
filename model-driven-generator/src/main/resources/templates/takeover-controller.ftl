package ${project.packageName}.${module.slug}.infra.in.rest;

import ${project.packageName}.${module.slug}.application.out.Takeover;
import ${project.packageName}.application.BusinessRuleException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What is taken over from the systems that were already there: how it goes, and who keeps each thing. */
@RestController("${module.slug}TakeoverController")
@RequestMapping("/takeover/${module.slug}")
<#if takeoverRoles?has_content>
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole(${takeoverRoles?map(r -> "'" + jstr(r?replace("'", "''")) + "'")?join(", ")})")
</#if>
@RequiredArgsConstructor
public class TakeoverController {

    final Takeover takeover;

    @GetMapping
    public List<Takeover.State> states() {
        return takeover.states();
    }

    /** Every row there against what there is here: it reads the whole table. */
    @GetMapping("/{name}/differences")
    public Takeover.Differences differences(@PathVariable("name") String name) {
        return takeover.copy(name).differences();
    }

    /**
     * From now on it is kept here. Refused while something is not the same: nobody may be writing there any more.
     *
     * @param anyway whatever the differences
     */
    @PostMapping("/{name}/here")
    @Transactional
    public Takeover.State here(@PathVariable("name") String name, @RequestParam(name = "anyway", defaultValue = "false") boolean anyway) {
        return turn(name, true, anyway);
    }

    /** The way back. What has been done here since has to be there already, or it is refused too. */
    @PostMapping("/{name}/there")
    @Transactional
    public Takeover.State there(@PathVariable("name") String name, @RequestParam(name = "anyway", defaultValue = "false") boolean anyway) {
        return turn(name, false, anyway);
    }

    /** Copies everything again, while it is still kept there. */
    @PostMapping("/{name}/again")
    public Takeover.Again again(@PathVariable("name") String name) {
        var copy = takeover.copy(name);
        if (takeover.state(copy).here()) throw BusinessRuleException.conflict(copy.name() + " is kept here: copying it again would undo what has been done");
        return copy.again();
    }

    private Takeover.State turn(String name, boolean here, boolean anyway) {
        var copy = takeover.copy(name);
        if (!anyway) {
            var waiting = takeover.state(copy).waiting();
            if (waiting > 0) throw BusinessRuleException.conflict(waiting + " of " + copy.name() + " point to something that has not arrived");
            var differences = copy.differences();
            if (differences.count() > 0) throw BusinessRuleException.conflict(differences.count() + " of " + copy.name() + " are not the same here and in " + copy.system());
        }
        takeover.turn(copy.name(), here);
        return takeover.state(copy);
    }
}
