package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «booking» example. */
class HostileHlaBookingGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("../sample/hla-booking/model-driven-store.yaml");
    }

    @Override
    String projectId() {
        return "booking";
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
