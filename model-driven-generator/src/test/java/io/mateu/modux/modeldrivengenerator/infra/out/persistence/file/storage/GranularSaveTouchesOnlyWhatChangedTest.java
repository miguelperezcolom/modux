package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelJsonSchemaGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A model written by hand keeps its comments and its layout: saving the store (a re-import, the
 * editor adding one element) writes only the elements that changed and deletes only the ones
 * that are gone.
 */
class GranularSaveTouchesOnlyWhatChangedTest {

    private static final String HAND_WRITTEN = """
            # Una reserva que el CRS ha cancelado: basta su localizador.
            id: model-anulada
            name: ReservaAnulada
            fields:
              - {id: f-loc, name: localizador, basicType: true, type: string}
            """;

    @Test
    void savingOneElementLeavesTheOthersAsTheyWereWritten(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("models"));
        Files.writeString(root.resolve("models/model-anulada.yaml"), HAND_WRITTEN);
        Files.writeString(root.resolve("models/model-vieja.yaml"), "id: model-vieja\nname: Vieja\n");
        var repository = new CommonFileRepository(new MonolithicYamlStorageFormat(), new GranularYamlStorageFormat(),
                new ModelJsonSchemaGenerator());
        repository.loadFrom(root.toString());

        var added = ModelYaml.reader().readValue("id: model-nueva\nname: Nueva\n", ModelEntity.class);
        repository.save(added);
        repository.deleteAllById(List.of("model-vieja"), ModelEntity.class);

        assertThat(Files.readString(root.resolve("models/model-anulada.yaml"))).isEqualTo(HAND_WRITTEN);
        assertThat(root.resolve("models/model-nueva.yaml")).exists();
        assertThat(root.resolve("models/model-vieja.yaml")).doesNotExist();
    }
}
