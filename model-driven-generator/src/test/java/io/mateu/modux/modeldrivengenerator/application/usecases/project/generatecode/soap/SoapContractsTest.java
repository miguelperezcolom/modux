package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.soap;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.junit.jupiter.api.Test;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.SchemaFactory;
import java.io.StringReader;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The SOAP projection: a Request/Response element pair per exposedAsSoap use case, types from the models. */
class SoapContractsTest {

    private static ModelFieldEntity field(String name, FieldDataType type, String modelId) {
        return new ModelFieldEntity("f-" + name, name, modelId == null, type, modelId, false, null, List.of());
    }

    private static final Map<String, ModelEntity> MODELS = Map.of(
            "m-in", new ModelEntity("m-in", "Alta", List.of(
                    field("localizador", FieldDataType.string, null),
                    field("llegada", FieldDataType.date, null),
                    field("huespedes", FieldDataType.array, "m-huesped")), List.of(), null),
            "m-huesped", new ModelEntity("m-huesped", "Huesped", List.of(field("nombre", FieldDataType.string, null)), List.of(), null));

    @Test
    void aValidSchemaWithAnElementPairPerUseCase() throws Exception {
        var alta = UseCaseEntity.builder().id("uc-alta").name("Alta").exposedAsSoap(true).inputModelId("m-in").outputModelId("m-huesped").build();
        var anular = UseCaseEntity.builder().id("uc-anular").name("Anular").exposedAsSoap(true).build();

        var contract = SoapContracts.of("com.acme", "reservas", List.of(alta, anular), n -> n, MODELS::get);

        assertThat(contract.namespace()).isEqualTo("http://com.acme/reservas");
        assertThat(contract.xsd())
                .contains("<xs:element name=\"AltaRequest\">")
                .contains("<xs:element name=\"llegada\" type=\"xs:date\" minOccurs=\"0\"/>")
                .contains("<xs:element name=\"huespedes\" type=\"tns:Huesped\" minOccurs=\"0\" maxOccurs=\"unbounded\"/>")
                .contains("<xs:complexType name=\"Huesped\">")
                .contains("<xs:element name=\"AnularResponse\">");
        assertThat(contract.operations()).extracting(SoapContracts.Operation::hasOutput).containsExactly(true, false);
        // it is a schema an XML parser accepts
        SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).newSchema(new StreamSource(new StringReader(contract.xsd())));
    }
}
