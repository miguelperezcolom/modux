package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «hotel-checkin» example. */
class HostileHotelCheckinGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("src/test/resources/examples/hotel-checkin-store.yaml");
    }

    @Override
    String projectId() {
        return "hotel-checkin";
    }

    @Override
    int minimumInjected() {
        return 10;
    }

    @Override
    int minimumHolders() {
        return 3;
    }
}
