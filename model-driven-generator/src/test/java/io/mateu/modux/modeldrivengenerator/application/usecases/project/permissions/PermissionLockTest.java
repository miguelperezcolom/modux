package io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PermissionLockTest {

    static final PermissionLock SALES = PermissionLock.empty().with(Map.of("sales", List.of("orders.view", "orders.legacy", "orders.cancel")));

    @Test
    void itOnlyGrowsAndARetiredBitIsNeverTaken() {
        assertThat(SALES.contexts().get("sales")).isEqualTo(new PermissionLock.Context(1, List.of("orders.view", "orders.legacy", "orders.cancel"), Map.of()));
        var without = SALES.with(Map.of("sales", List.of("orders.view", "orders.cancel")));
        assertThat(without.contexts().get("sales")).isEqualTo(new PermissionLock.Context(2, Arrays.asList("orders.view", null, "orders.cancel"), Map.of(1, "orders.legacy")));
        // a new one, and the retired name again: both at the end
        var after = without.with(Map.of("sales", List.of("orders.refund", "orders.legacy", "orders.view", "orders.cancel"))).contexts().get("sales");
        assertThat(after.bits()).containsExactly("orders.view", null, "orders.cancel", "orders.refund", "orders.legacy");
        assertThat(after.version()).isEqualTo(3);
    }

    @Test
    void theSameModelLeavesItAsItIsWhateverTheOrder() {
        assertThat(SALES.with(Map.of("sales", List.of("orders.cancel", "orders.view", "orders.legacy")))).isEqualTo(SALES);
    }

    @Test
    void aContextThatLeavesTheModelKeepsItsBits() {
        assertThat(SALES.with(Map.of("stock", List.of("stock.view"))).contexts().keySet()).containsExactly("sales", "stock");
    }

    @Test
    void whatWasReleasedCannotChangeHands() {
        assertThat(SALES.with(Map.of("sales", List.of("orders.view", "orders.refund"))).changesOfOwnerSince(SALES)).isEmpty();
        for (var wrong : List.of(
                "{\"sales\":{\"v\":2,\"bits\":[\"orders.cancel\",\"orders.legacy\",\"orders.view\"]}}",  // reordered
                "{\"sales\":{\"v\":2,\"bits\":[\"orders.view\"]}}",                                       // cut
                "{\"sales\":{\"v\":1,\"bits\":[\"orders.view\",\"orders.legacy\",\"orders.cancel\",\"x.y\"]}}", // same version
                "{}")) {
            assertThat(PermissionLock.parse(wrong).changesOfOwnerSince(SALES)).as(wrong).isNotEmpty();
        }
        var retired = SALES.with(Map.of("sales", List.of("orders.view", "orders.cancel")));
        assertThat(PermissionLock.parse("{\"sales\":{\"v\":3,\"bits\":[\"orders.view\",\"orders.refund\",\"orders.cancel\"]}}").changesOfOwnerSince(retired))
                .containsExactly("sales: bit 1 was retired, and orders.refund takes it");
    }

    @Test
    void itIsWrittenAndReadAndTheApplicationsGetTheWireFormat(@TempDir Path dir) throws Exception {
        var lock = SALES.with(Map.of("sales", List.of("orders.view", "orders.cancel"), "stock", List.of("stock.view")));
        lock.write(dir);
        assertThat(PermissionLock.read(dir)).isEqualTo(lock);
        assertThat(lock.permissionsJson(List.of("sales")).replaceAll("\\s", "")).isEqualTo("{\"sales\":{\"v\":2,\"bits\":[\"orders.view\",null,\"orders.cancel\"]}}");
        Files.writeString(dir.resolve(PermissionLock.FILE), "<<<<<<< HEAD\n{}");
        assertThatThrownBy(() -> PermissionLock.read(dir)).isInstanceOf(IllegalArgumentException.class);
    }
}
