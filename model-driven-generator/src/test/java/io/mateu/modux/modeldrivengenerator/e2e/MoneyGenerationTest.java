package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * X-07: a money field with a {@code currencyField} gets the currency column (added next to it, or a
 * field of the model shared by several amounts); the aggregate fills an empty currency with the
 * caller's default and rounds every amount to its currency's scale; the context gets Money,
 * Currencies (the model's rules) and the default currency per scope.
 */
@SpringBootTest
class MoneyGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/money.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void amountsGetTheirCurrencyAndAreRoundedByIt(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        // the companion currency column, once; the shared one is the model's own field
        var sql = flat(read(output, "V1__baseline.sql"));
        assertThat(sql).contains("col_daily_price numeric(19, 4)", "col_price_currency varchar(3)", "col_currency varchar(255)");
        assertThat(sql.split("col_price_currency ").length - 1).isEqualTo(1);

        var domain = flat(read(output, "Tariff.java"));
        assertThat(domain).contains(
                "private void normalizeMoney()",
                "this.priceCurrency = com.example.rental.fleet.domain.shared.Currencies.defaultCurrency();",
                "Currencies.isKnown(this.currency)",
                "this.dailyPrice = com.example.rental.fleet.domain.shared.Currencies.round(this.dailyPrice, this.priceCurrency);",
                "this.fuelCharge = com.example.rental.fleet.domain.shared.Currencies.round(this.fuelCharge, this.currency);",
                "this.adminFee = com.example.rental.fleet.domain.shared.Currencies.round(this.adminFee, null);",
                "public com.example.rental.fleet.domain.shared.Money getDailyPriceMoney()",
                "BusinessRuleException.invalid(\"currency: unknown currency \" + this.currency)");
        // the shared currency is checked once
        assertThat(domain.split("Currencies.isKnown\\(this.currency\\)").length - 1).isEqualTo(1);
        assertThat(domain.indexOf("normalizeMoney();")).isLessThan(domain.indexOf("// invariant"));

        var currencies = flat(read(output, "Currencies.java"));
        assertThat(currencies).contains(
                "MODEL_DEFAULT = \"EUR\"",
                "ROUNDING = RoundingMode.HALF_UP",
                "Map.ofEntries(Map.entry(\"PTS\", 0))",
                "Map.ofEntries(Map.entry(\"CHF\", RoundingMode.HALF_EVEN))");
        assertThat(flat(read(output, "Money.java"))).contains("public record Money(BigDecimal amount, String currency)",
                "Cannot mix");
        var settings = flat(read(output, "FleetMoneySettings.java"));
        assertThat(settings).contains("\"modux.money.default-currency.\" + scope", "scopes.current()",
                "Currencies.use(this::defaultCurrency)");
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".").replace("< ", "<");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .filter(p -> p.toString().contains("/src/main/"))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
