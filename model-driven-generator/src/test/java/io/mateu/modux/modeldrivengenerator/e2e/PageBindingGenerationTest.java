package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PageBindingGenerationTest {
    @Autowired ModelLintService lint;
    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generator;
    @TempDir Path work;

    private void load(String type) throws Exception {
        var model = Files.readString(Path.of("src/test/resources/examples/model-pages-store.yaml"));
        var file = Files.writeString(work.resolve("model.yaml"), model.replace("name: OrderDetails,", "name: OrderDetails," + type));
        repository.loadFrom(file.toString());
    }

    private void generate() {
        generator.handle(new GenerateCodeCommand("portal", work.resolve("out").toString(), null, true));
    }

    @Test void modelOnlyPagesInferFormsAndKeepExplicitChoices() throws Exception {
        for (String type : new String[]{"", " type: PAGE,", " type: '',"}) {
            load(type);
            assertThat(lint.lint()).noneMatch(f -> f.severity() == LintSeverity.ERROR);
            generate();
            var orders = work.resolve("out/sales/orders/src/main");
            var cases = work.resolve("out/support/cases/src/main");
            assertThat(Files.readString(orders.resolve("java/com/example/portal/orders/infra/in/ui/pages/orderdetails/OrderDetailsPage.java")))
                    .contains("String orderCode;").doesNotContain("CrudAdapterHelper");
            assertThat(Files.readString(cases.resolve("java/com/example/portal/cases/infra/in/ui/pages/casedetails/CaseDetailsPage.java")))
                    .contains("Integer caseNumber;");
            assertThat(orders.resolve("resources/forms/OrderDetails.form.json")).exists();
        }
    }

    @Test void anInvalidPageInAnotherServiceDoesNotBlockTheSelectedView() throws Exception {
        var model = Files.readString(Path.of("src/test/resources/examples/model-pages-store.yaml"))
                .replace("name: OrderDetails,", "name: OrderDetails, type: CRUD,") + """

                views:
                - {id: support-view, name: SupportView, kind: CURATED, memberIds: [help]}
                """;
        repository.loadFrom(Files.writeString(work.resolve("view.yaml"), model).toString());
        var output = work.resolve("partial");
        generator.handle(new GenerateCodeCommand("portal", output.toString(), null, true, "support-view"));
        assertThat(output.resolve("support/cases/src/main/resources/forms/CaseDetails.form.json")).exists();
        try (var files = Files.walk(output)) {
            assertThat(files.map(path -> path.getFileName().toString())).doesNotContain("OrderDetailsPage.java");
        }
        assertThatThrownBy(this::generate).hasMessageContaining("order-page");
    }

    @Test void incompatibleAndUnknownBindingsAreReportedBeforeWriting() throws Exception {
        for (var type : new String[]{"CRUD", "UNKNOWN"}) {
            load(" type: " + type + ",");
            assertThat(lint.lint()).anyMatch(f -> f.severity() == LintSeverity.ERROR
                    && f.ruleId().equals("page-binding") && f.elementId().equals("order-page")
                    && f.message().contains(type));
            assertThatThrownBy(this::generate).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("order-page").hasMessageContaining(type);
            assertThat(work.resolve("out")).doesNotExist();
        }
    }

    /** The orders listing opens the page: what the query answers fills it, by the id in the address. */
    @Test void aModelPageOpenedFromAListingLoadsItsRecord() throws Exception {
        var model = Files.readString(Path.of("src/test/resources/examples/model-pages-store.yaml"))
                .replace("pageIds: [order-page]", "path: /shop, pageIds: [orders-page]") + """
                - id: orders-page
                  name: Orders
                  type: PAGE
                  content:
                  - {id: orders-list, kind: listing, queryServiceId: order-queries, queryOperationId: find-orders, detailPageId: order-page}
                queryServices:
                - id: order-queries
                  name: OrderQueries
                  boundedContextId: orders
                  operations:
                  - {id: find-orders, name: findOrders, outputModelId: order-view, cardinality: List}
                """;
        repository.loadFrom(Files.writeString(work.resolve("record.yaml"), model).toString());
        assertThat(lint.lint()).noneMatch(f -> f.severity() == LintSeverity.ERROR);
        generate();
        var page = Files.readString(work.resolve("out/sales/orders/src/main/java/com/example/portal/orders/infra/in/ui/pages/orderdetails/OrderDetailsPage.java")).replaceAll("\\s+", " ");
        assertThat(page).contains("\"shop/order-page/:id\", OrderDetailsPage.class.getName())", "implements ComponentTreeSupplier, PostHydrationHandler",
                "queryService.findOrders(null)", "orderCode = row.orderCode();");
        assertThat(Files.readString(work.resolve("out/sales/orders/src/main/java/com/example/portal/orders/infra/in/ui/pages/orders/OrdersPage.java")).replaceAll("\\s+", " "))
                .contains("mount + \"/order-page/\"");
        // the page nobody opens with a record stays a plain form
        assertThat(Files.readString(work.resolve("out/support/cases/src/main/java/com/example/portal/cases/infra/in/ui/pages/casedetails/CaseDetailsPage.java")))
                .contains("Integer caseNumber;").doesNotContain("PostHydrationHandler");
    }
}
