package ${project.packageName}.pact;

import au.com.dius.pact.provider.junitsupport.State;
import org.springframework.context.ApplicationContext;

/**
 * What has to exist before a call of a pact is made. Yours: created once, never overwritten.
 * One method per state the pacts name («given» in most tools):
 *
 * <pre>
 * {@code @State("order 1 exists")}
 * public void order1Exists() {
 *     context.getBean(OrderEntityRepository.class).save(...);
 * }
 * </pre>
 */
public class PactStates {

    final ApplicationContext context;

    public PactStates(ApplicationContext context) {
        this.context = context;
    }
<#list states as s>

    @State("${s.name?j_string}")
    public void ${s.method}() {
        // TODO: leave the data this state needs
    }
</#list>
}
