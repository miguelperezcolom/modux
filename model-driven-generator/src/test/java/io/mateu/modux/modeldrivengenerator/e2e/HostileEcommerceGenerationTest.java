package io.mateu.modux.modeldrivengenerator.e2e;

import java.nio.file.Path;

/** The same hostile-text checks on the «ecommerce» example. */
class HostileEcommerceGenerationTest extends HostileModelGenerationTest {

    @Override
    Path store() {
        return Path.of("src/test/resources/examples/ecommerce-store.yaml");
    }

    @Override
    String projectId() {
        return "ecommerce";
    }

    @Override
    int minimumInjected() {
        return 10;
    }

    @Override
    int minimumHolders() {
        return 1;
    }
}
