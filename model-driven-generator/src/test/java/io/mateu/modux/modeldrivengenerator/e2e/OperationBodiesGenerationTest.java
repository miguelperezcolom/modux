package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** What an operation does is written from its model: conditions, values and events; only what it does not say is a hook. */
@SpringBootTest
class OperationBodiesGenerationTest {

    static final Path MODEL = Path.of("src/test/resources/stores/operation-bodies.yaml").toAbsolutePath();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @TempDir
    static Path out;

    static boolean generated;

    @BeforeEach
    void generate() {
        if (generated) return;
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("proyecto", out.toString(), null, false));
        generated = true;
    }

    @Test
    void the_body_says_everything_the_model_says() throws Exception {
        var body = file("RetirarArticuloOperation.java");
        assertThat(body)
                .contains("input.cantidad().compareTo(context.unidades()) <= 0", "BusinessRuleException.conflict(\"Hay bastantes\")")
                .contains("context.unidades() - input.cantidad()")
                .contains("context.precio().multiply(java.math.BigDecimal.valueOf(context.unidades()))")
                .as("without a value, what is received with that name").contains("context.motivo(input.motivo());")
                .contains("BusinessDate.today().plusDays(7)")
                .contains("Estado.AGOTADO);", "Estado.BAJO);", "Estado.ACTIVO);")
                .as("without units it cannot be said that few are left").contains("if ((context.unidades() != null && context.unidades().compareTo(Integer.valueOf(10)) < 0))")
                .doesNotContain("UnsupportedOperationException", "@FunctionalInterface");
        assertThat(file("DefaultRetirarArticuloOperation.java")).doesNotContain("UnsupportedOperationException");
        assertThat(exists("BusinessDate.java")).as("a step says today").isTrue();
    }

    @Test
    void a_list_is_gone_through_and_each_element_is_read_as_what_it_is() throws Exception {
        assertThat(file("RecibirArticuloOperation.java"))
                .contains("for (var lote : com.ejemplos.almacen.almacen.domain.ListItem.of(context.lotes())) {")
                .contains("lote.date(\"caduca\") == null ||")
                .contains("context.unidades() + lote.integer(\"unidades\")")
                .contains("java.math.BigDecimal.valueOf(lote.integer(\"unidades\"))")
                .contains("context.lotes(input.lotes());", "etiquetar(context, input, lote);", "domain.ListItem lote) {");
        assertThat(file("ListItem.java")).contains("public record ListItem(");
    }

    @Test
    void an_operation_runs_another_with_what_is_at_hand() throws Exception {
        assertThat(file("ReponerArticuloOperation.java").replaceAll("\\s+", ""))
                .as("from the element of the loop, and from what it receives").contains("newApuntarArticuloOperation(){}.execute(context,newApuntarArticuloOperation.Input(lote.integer(\"unidades\"),input.motivo()));")
                .as("one with something by hand is not run without it").contains("archivardespues(context,input);");
        assertThat(file("ReponerArticuloUseCase.java").replaceAll("\\s+", "")).as("what it announces goes out too").contains("if(articulo.announced(\"ArticuloRepuesto\"))");
    }

    @Test
    void a_domain_service_works_on_the_aggregates_the_use_case_loads_and_saves() throws Exception {
        assertThat(file("Almacenaje.java").replaceAll("\\s+", ""))
                .contains("recordGuardarInput(Integerunidades,Stringmotivo){}")
                .as("in the order its steps name them").contains("defaultvoidguardar(com.ejemplos.almacen.almacen.domain.aggregates.hueco.Huecohueco,com.ejemplos.almacen.almacen.domain.aggregates.articulo.Articuloarticulo,GuardarInputinput){")
                .contains("articulo.getEstado()", "hueco.ocupar(new", "OcuparHuecoOperation.Input(input.unidades()));")
                .contains("ApuntarArticuloOperation.Input(input.unidades(),input.motivo()));", "hueco.getLibres()", "ponerelcartel(hueco,articulo,input);")
                .as("it is who calls it who saves").doesNotContain("guardarelhueco", "Repository");
        assertThat(file("DefaultAlmacenaje.java")).contains("Manda imprimir el cartel de completo", "void ponerelcartel(").doesNotContain("void guardar(");
        assertThat(file("GuardarEnHuecoUseCase.java").replaceAll("\\s+", ""))
                .contains("almacenaje.guardar(hueco,articulo,new", "Almacenaje.GuardarInput(command.unidades(),command.motivo()));")
                .as("what an aggregate announced inside goes out").contains("if(articulo.announced(\"ArticuloRepuesto\"))");
    }

    @Test
    void one_element_of_a_list_changes_or_goes_and_another_is_added() throws Exception {
        assertThat(file("GastarArticuloOperation.java"))
                .contains("var buscarelloteItems = new java.util.ArrayList<>(com.ejemplos.almacen.almacen.domain.ListItem.of(context.lotes()));",
                        "for (var lote : java.util.List.copyOf(buscarelloteItems)) {", "buscarelloteItems.removeIf(other -> other == lote);")
                .contains("lote.set(\"unidades\", lote.integer(\"unidades\") == null || input.cantidad() == null ? null : lote.integer(\"unidades\") - input.cantidad());",
                        "context.lotes(com.ejemplos.almacen.almacen.domain.ListItem.json(buscarelloteItems));")
                .doesNotContain("Written by hand");
        assertThat(file("AnadirArticuloOperation.java"))
                .contains("context.lotes(com.ejemplos.almacen.almacen.domain.ListItem.join(com.ejemplos.almacen.almacen.domain.ListItem.of(context.lotes()), "
                        + "com.ejemplos.almacen.almacen.domain.ListItem.one(input.lote(), \"codigo:string\", \"unidades:integer\", \"coste:money\", \"caduca:date\")));")
                .doesNotContain("Written by hand");
        assertThat(file("GastarLoteUseCase.java")).contains("articulo.gastar(").doesNotContain("steps.");
        assertThat(file("AnadirLoteUseCase.java")).contains("articulo.anadir(").doesNotContain("steps.");
    }

    @Test
    void two_aggregates_of_a_kind_are_told_apart_by_what_each_is_called() throws Exception {
        assertThat(file("Almacenaje.java").replaceAll("\\s+", ""))
                .contains("Huecoorigen,com.ejemplos.almacen.almacen.domain.aggregates.hueco.Huecodestino,MoverInputinput)")
                .contains("destino.getLibres()", "origen.getLibres()", "origen.liberar(new", "destino.ocupar(new");
        assertThat(file("MoverEntreHuecosUseCase.java").replaceAll("\\s+", ""))
                .contains("HuecoId(Long.valueOf(String.valueOf(command.origenId())))", "HuecoId(Long.valueOf(String.valueOf(command.destinoId())))")
                .as("saved one after the other, the same one twice would keep only half of it").contains("origenanddestinoarethesameHueco")
                // compared once loaded: "1" and "01" name the same record
                .contains("if(java.util.Objects.equals(origen.getId(),destino.getId())){")
                .doesNotContain("String.valueOf(command.destinoId()).equals(String.valueOf(command.origenId()))")
                .contains("almacenaje.mover(origen,destino,new", "huecoRepository.save(origen);", "huecoRepository.save(destino);", "@Transactional")
                .as("the event is of the one that announced it").contains("if(origen.announced(\"HuecoLiberado\"))",
                        "HuecoLiberadoEvent(String.valueOf(origen.getId().value()),String.valueOf(origen.getId().value()),origen.getLibres())")
                .doesNotContain("destino.announced");
    }

    @Test
    void what_it_does_not_say_is_a_hook() throws Exception {
        assertThat(file("ArchivarArticuloOperation.java")).contains("limpiar(context);", "default void limpiar(ArticuloOperationContext context) {");
        assertThat(file("DefaultArchivarArticuloOperation.java"))
                .contains("public void limpiar(ArticuloOperationContext context) {", "Quita del nombre lo que sobra", "throw new UnsupportedOperationException(");
    }

    @Test
    void an_event_of_a_branch_goes_out_only_when_the_operation_went_through_it() throws Exception {
        assertThat(file("RetirarArticuloOperation.java")).contains("context.announce(\"ArticuloAgotado\");");
        var useCase = file("RetirarUnidadesUseCase.java");
        assertThat(useCase).contains("if (articulo.announced(\"ArticuloAgotado\")) { streamBridge.send(\"articuloagotado\"")
                .doesNotContain("announced(\"UnidadesRetiradas\")");
    }

    @Test
    void a_rule_can_compare_with_a_value_of_an_enumeration() throws Exception {
        assertThat(file("Articulo.java")).contains("Objects.equals(this.estado, Estado.AGOTADO)", "Agotado, y quedan unidades");
    }

    private static boolean exists(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return files.anyMatch(f -> f.endsWith(name));
        }
    }

    /** The file in one line: how it is formatted is not what is tested. */
    @Test
    void an_element_added_to_a_list_is_one_object_of_the_elements_fields() throws Exception {
        var item = file("ListItem.java");
        assertThat(item).contains("public static List<ListItem> one(String json, String... fields)",
                "One element is expected: a JSON object", "\" is not a \" + type");
        var operation = file("AnadirArticuloOperation.java").replaceAll("\\s+", "");
        assertThat(operation).contains("ListItem.one(input.lote(),\"codigo:string\",\"unidades:integer\",\"coste:money\",\"caduca:date\")");
    }

    private static String file(String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow())
                    .replaceAll("\\s+", " ").replace("( ", "(");
        }
    }
}
