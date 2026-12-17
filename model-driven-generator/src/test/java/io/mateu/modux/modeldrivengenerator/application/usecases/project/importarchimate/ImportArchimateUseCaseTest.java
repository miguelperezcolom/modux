package io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.boundedcontext.vo.SubdomainType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateElementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateRelationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ImportArchimateUseCaseTest {

    @Autowired CommonFileRepository repository;
    @Autowired ImportArchimateUseCase importArchimate;

    /** Archi's own file: two components (one marked external), an event the first triggers, an actor. */
    static final String ARCHI = """
            <?xml version="1.0" encoding="UTF-8"?>
            <archimate:model xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                xmlns:archimate="http://www.archimatetool.com/archimate" name="Hotel" id="m1" version="5.0.0">
              <folder name="Application" id="f1" type="application">
                <element xsi:type="archimate:ApplicationComponent" name="Reservas" id="id-res">
                  <documentation>Reservas del hotel</documentation>
                  <property key="subdomain" value="core"/>
                </element>
                <element xsi:type="archimate:ApplicationComponent" name="Opera PMS" id="id-opera">
                  <property key="modux" value="external"/>
                </element>
                <element xsi:type="archimate:ApplicationEvent" name="Reserva confirmada" id="id-ev"/>
              </folder>
              <folder name="Business" id="f2" type="business">
                <element xsi:type="archimate:BusinessActor" name="Recepcionista" id="id-actor"/>
              </folder>
              <folder name="Relations" id="f3" type="relations">
                <element xsi:type="archimate:TriggeringRelationship" id="r1" source="id-res" target="id-ev"/>
                <element xsi:type="archimate:ServingRelationship" id="r2" source="id-res" target="id-actor"/>
                <element xsi:type="archimate:FlowRelationship" name="reservas" id="r3" source="id-res" target="id-opera"/>
              </folder>
              <folder name="Views" id="f4" type="diagrams">
                <element xsi:type="archimate:ArchimateDiagramModel" name="Default View" id="v1"/>
              </folder>
            </archimate:model>
            """;

    /** The same, as the Open Group exchange format exports it. */
    static final String EXCHANGE = """
            <?xml version="1.0" encoding="UTF-8"?>
            <model xmlns="http://www.opengroup.org/xsd/archimate/3.0/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" identifier="m1">
              <name xml:lang="es">Hotel</name>
              <elements>
                <element identifier="id-res" xsi:type="ApplicationComponent">
                  <name xml:lang="es">Reservas</name>
                  <documentation xml:lang="es">Reservas del hotel</documentation>
                  <properties><property propertyDefinitionRef="pd1"><value xml:lang="es">CORE</value></property></properties>
                </element>
                <element identifier="id-opera" xsi:type="ApplicationComponent">
                  <name xml:lang="es">Opera PMS</name>
                  <properties><property propertyDefinitionRef="pd2"><value>external</value></property></properties>
                </element>
                <element identifier="id-ev" xsi:type="ApplicationEvent"><name xml:lang="es">Reserva confirmada</name></element>
                <element identifier="id-actor" xsi:type="BusinessActor"><name xml:lang="es">Recepcionista</name></element>
              </elements>
              <relationships>
                <relationship identifier="r1" source="id-res" target="id-ev" xsi:type="Triggering"/>
                <relationship identifier="r2" source="id-res" target="id-actor" xsi:type="Serving"/>
                <relationship identifier="r3" source="id-res" target="id-opera" xsi:type="Flow"><name xml:lang="es">reservas</name></relationship>
              </relationships>
              <propertyDefinitions>
                <propertyDefinition identifier="pd1" type="string"><name>subdomain</name></propertyDefinition>
                <propertyDefinition identifier="pd2" type="string"><name>modux</name></propertyDefinition>
              </propertyDefinitions>
            </model>
            """;

    @Test
    void archisFileBootstrapsContextsEventsAndTheRest(@TempDir Path tmp) throws Exception {
        assertImported(tmp, "hotel.archimate", ARCHI);
    }

    @Test
    void theExchangeFormatGivesTheSame(@TempDir Path tmp) throws Exception {
        assertImported(tmp, "hotel.xml", EXCHANGE);
    }

    @Test
    void aDoctypeIsRefused() {
        var xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE m [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                <archimate:model xmlns:archimate="http://www.archimatetool.com/archimate" name="&x;"/>
                """;
        assertThatThrownBy(() -> ArchimateReader.read(new ByteArrayInputStream(xxe.getBytes(StandardCharsets.UTF_8))))
                .hasMessageContaining("DOCTYPE");
    }

    private void assertImported(Path tmp, String fileName, String xml) throws Exception {
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, """
                projects:
                - {id: p, name: Hotel, packageName: com.acme.hotel, outputPath: out}
                """);
        repository.loadFrom(model.toString());
        var file = tmp.resolve(fileName);
        Files.writeString(file, xml);

        var result = importArchimate.handle(new ImportArchimateCommand(file.toString()));

        assertThat(result).isEqualTo(new ImportArchimateUseCase.Result(1, 1, 1, 1, 2));
        var reservas = repository.findById("bc-am-id-res", BoundedContextEntity.class).orElseThrow();
        assertThat(reservas.name()).isEqualTo("Reservas");
        assertThat(reservas.subdomainType()).isEqualTo(SubdomainType.CORE);
        assertThat(reservas.description()).isEqualTo("Reservas del hotel");
        assertThat(reservas.domainEventIds()).containsExactly("ev-am-id-ev");
        assertThat(repository.findById("ev-am-id-ev", DomainEventEntity.class).orElseThrow().name()).isEqualTo("ReservaConfirmada");
        assertThat(repository.findById("ext-am-id-opera", ExternalSystemEntity.class).orElseThrow().name()).isEqualTo("Opera PMS");
        assertThat(repository.findById("am-id-actor", ArchimateElementEntity.class).orElseThrow().concept()).isEqualTo("BusinessActor");
        var flow = repository.findById("amr-r3", ArchimateRelationEntity.class).orElseThrow();
        assertThat(flow.sourceId()).isEqualTo("bc-am-id-res");
        assertThat(flow.targetId()).isEqualTo("ext-am-id-opera");
        assertThat(flow.type()).isEqualTo("flow");
        assertThat(flow.label()).isEqualTo("reservas");
        // the triggering that made the event the context's is structure now, not a drawn relation
        assertThat(repository.findById("amr-r1", ArchimateRelationEntity.class)).isEmpty();

        // re-importing keeps what was modelled in modux since
        repository.save(reservas.toBuilder().aggregateIds(java.util.List.of("agg-reserva")).build());
        importArchimate.handle(new ImportArchimateCommand(file.toString()));
        assertThat(repository.findById("bc-am-id-res", BoundedContextEntity.class).orElseThrow().aggregateIds())
                .containsExactly("agg-reserva");
    }
}
