import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.workflow.EventConductorWorkflowDefinition;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import java.nio.file.Path;
import java.util.List;

/** Exercise the actual Modux translator with embedded workers instead of an HTTP task destination. */
public class CompileDefinition {
    public static void main(String[] args) throws Exception {
        var flow = new YAMLMapper().readValue(Path.of("reservation.yaml").toFile(), WorkflowEntity.class);
        var definition = EventConductorWorkflowDefinition.of(flow, List.of(), page -> null, "orders");
        definition.put("id", flow.id());
        definition.put("status", "ACTIVE");
        definition.put("version", 1);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(
                Path.of("workflows/reserve-order.workflow.json").toFile(), definition);
    }
}
