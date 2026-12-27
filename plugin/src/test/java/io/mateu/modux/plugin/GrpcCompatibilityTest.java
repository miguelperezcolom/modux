package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.grpc.GrpcContracts;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.apache.maven.plugin.MojoFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GrpcCompatibilityTest {
    @TempDir Path temp;
    Path released, current, file;

    private static ModelFieldEntity field(String name, FieldDataType type, String model) {
        return new ModelFieldEntity(name, name, model == null, type, model, false, null, List.of());
    }

    private static final ModelFieldEntity SKU = field("sku", FieldDataType.string, null);
    private static final ModelFieldEntity COUNT = field("count", FieldDataType.integer, null);
    private static final ModelFieldEntity LINES = field("lines", FieldDataType.array, "lines");

    private static String proto(ModelFieldEntity... fields) {
        var order = UseCaseEntity.builder().id("order").name("Order").exposedAsGrpc(true).inputModelId("input").build();
        var models = Map.of("input", new ModelEntity("input", "Input", List.of(fields), List.of(), null),
                "lines", new ModelEntity("lines", "Line", List.of(SKU), List.of(), null));
        return GrpcContracts.of("Sales", "example", "sales", List.of(order), n -> n, models::get).proto();
    }

    @BeforeEach
    void snapshot() throws Exception {
        released = Files.createDirectory(temp.resolve("released"));
        current = Files.createDirectory(temp.resolve("current"));
        file = current.resolve("sales.proto");
        Files.writeString(released.resolve("sales.proto"), proto(SKU, COUNT, LINES));
    }

    @Test
    void identicalOrAppendedFieldsAndNewFilesAreCompatible() throws Exception {
        Files.writeString(file, proto(SKU, COUNT, LINES));
        assertEquals(List.of(), GrpcCompatibility.compare(released, current));
        Files.writeString(file, proto(SKU, COUNT, LINES, field("confirmed", FieldDataType.bool, null)));
        Files.writeString(current.resolve("other.proto"), proto().replace("example.sales", "example.other"));
        assertEquals(List.of(), GrpcCompatibility.compare(released, current));
    }

    @Test
    void reorderingChangesTheNumbersEvenWhenTypesAreUnchanged() throws Exception {
        Files.writeString(file, proto(COUNT, SKU, LINES));
        assertEquals(List.of("sales.proto OrderRequest.sku changed from optional string = 1 to optional string = 2",
                "sales.proto OrderRequest.count changed from optional int32 = 2 to optional int32 = 1"),
                GrpcCompatibility.compare(released, current));
        var mojo = new GrpcCheckMojo();
        mojo.baseline = released.toFile();
        mojo.current = current.toFile();
        assertThrows(MojoFailureException.class, mojo::execute);
    }

    @Test
    void removedMessagesAndFieldsAreReported() throws Exception {
        Files.writeString(file, proto(SKU, COUNT));
        var issues = GrpcCompatibility.compare(released, current);
        assertTrue(issues.contains("sales.proto message Line removed"));
        assertTrue(issues.contains("sales.proto OrderRequest.lines removed"));
        Files.move(file, current.resolve("renamed.proto"));
        assertEquals(List.of("sales.proto removed"), GrpcCompatibility.compare(released, current));
    }

    @Test
    void typeCardinalityNestedFieldAndRpcChangesBreakTheContract() throws Exception {
        var original = proto(SKU, COUNT, LINES);
        for (var change : List.of(proto(SKU, field("count", FieldDataType.number, null), LINES),
                original.replace("repeated Line", "Line"),
                original.replace("message Line {\n  optional string sku", "message Line {\n  optional bool sku"),
                original.replace("rpc Order ", "rpc Submit "),
                original.replace("returns (OrderReply)", "returns (Line)"),
                original.replace("example.sales", "example.store"))) {
            Files.writeString(file, change);
            assertFalse(GrpcCompatibility.compare(released, current).isEmpty(), change);
        }
    }

    @Test
    void neverPassesAnEmptyMalformedOrSelfComparison() throws Exception {
        assertThrows(IOException.class, () -> GrpcCompatibility.compare(released, current));
        assertThrows(IOException.class, () -> GrpcCompatibility.compare(released, released));
        for (var invalid : List.of("", proto() + "enum NewType {}\n", proto(SKU, COUNT).replace("count = 2", "count = 1"))) {
            Files.writeString(file, invalid);
            assertThrows(IOException.class, () -> GrpcCompatibility.compare(released, current));
        }
    }
}
