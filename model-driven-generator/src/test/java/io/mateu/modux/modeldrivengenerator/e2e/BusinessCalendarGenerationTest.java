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
 * The business date (X-08): TODAY, BUSINESS_DATE and «today» in rules read a calendar per scope, not
 * the server's clock. Date ranges (X-09): a dateRange field is two date columns, a DateRange value,
 * a from ≤ to check, overlap queries and a no-overlap rule.
 */
@SpringBootTest
class BusinessCalendarGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/business-calendar.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void rulesAndSystemValuesReadTheBusinessDateAndRangesAreTwoDates(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());

        generateCode.handle(new GenerateCodeCommand("desk", output.toString(), null, false));

        // the calendar: a domain facade, the port, its stored adapter (per scope) and its table
        assertThat(read(output, "BusinessDate.java")).contains("public static LocalDate today()");
        assertThat(read(output, "BusinessDates.java")).contains("LocalDate roll(String scope);", "String ALL = \"*\";");
        assertThat(read(output, "DeskStoredBusinessDates.java")).contains("BusinessDate.use(this);", "scopes.current()",
                "events.publishEvent(new BusinessDateRolled(key, from, to));", "modux.business-date.zone.");
        var baseline = read(output, "V1__baseline.sql");
        assertThat(baseline).contains("desk_business_date", "col_validity_from date", "col_validity_to date");

        // «today» in an invariant and in a precondition; BUSINESS_DATE given to the operation
        var booking = flat(read(output, "Booking.java"));
        assertThat(booking).contains("this.pickUp.compareTo(com.example.desk.desk.domain.shared.BusinessDate.today()) >= 0",
                "this.pickUp.compareTo(com.example.desk.desk.domain.shared.BusinessDate.today()) <= 0");
        assertThat(flat(read(output, "CloseBookingUseCase.java")))
                .contains("CloseBookingOperation.Input(com.example.desk.desk.domain.shared.BusinessDate.today())");

        // the range: two dates, one value, a check, the overlap query, the no-overlap rule
        var tariff = flat(read(output, "Tariff.java"));
        assertThat(tariff).contains("LocalDate validityFrom;", "LocalDate validityTo;", "public DateRange getValidity()",
                "!this.validityTo.isBefore(this.validityFrom)");
        assertThat(read(output, "DateRange.java")).contains("public boolean overlaps(DateRange other)");
        assertThat(flat(read(output, "TariffRepository.java"))).contains("findOverlappingValidity(java.time.LocalDate from, java.time.LocalDate to)");
        assertThat(flat(read(output, "TariffEntityRepository.java"))).contains(
                "(e.validityFrom is null or e.validityFrom <= :to) and (e.validityTo is null or e.validityTo >= :from)");
        var repo = flat(read(output, "TariffDBRepository.java"));
        assertThat(repo).contains("java.util.Objects.equals(other.getVehicleClass(), entity.getVehicleClass())",
                "java.util.Objects.equals(other.scope(), entity.scope())",
                "BusinessRuleException.conflict(\"Another tariff of this vehicle class covers some of those days\")");

        // a context that says neither gets neither
        try (Stream<Path> walk = Files.walk(output)) {
            assertThat(walk.filter(p -> p.getFileName().toString().equals("DateRange.java")).count()).isEqualTo(1);
        }
    }

    /** Without the formatter's line breaks. */
    private static String flat(String code) {
        return code.replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")").replace(" .", ".");
    }

    private static String read(Path output, String fileName) throws Exception {
        try (Stream<Path> walk = Files.walk(output)) {
            var file = walk.filter(p -> p.getFileName().toString().equals(fileName))
                    .findFirst().orElseThrow(() -> new AssertionError(fileName + " was not generated"));
            return Files.readString(file);
        }
    }
}
