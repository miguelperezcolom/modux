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
 * X-21: a projection with a {@code counter} keeps its read model counting what each row of the
 * source aggregate contributes (per key, per day of a range, under a condition), updated by the
 * aggregate's repository in the saving transaction; it is read by key and rebuilt from the rows.
 */
@SpringBootTest
class DerivedCountersGenerationTest {

    private static final Path MODEL = Path.of("src/test/resources/stores/derived-counters.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void theRepositoryKeepsTheCountsInItsTransaction(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        repository.loadFrom(MODEL.toAbsolutePath().normalize().toString());
        generateCode.handle(new GenerateCodeCommand("rental", output.toString(), null, false));

        var aggregate = flat(read(output, "Booking.java"));
        assertThat(aggregate).contains("public boolean countsInClassAvailability() { return",
                "!java.util.Objects.equals(this.status, \"CANCELLED\")",
                "public boolean countsInBookingsByStatus() { return true;");

        var repo = flat(read(output, "BookingDBRepository.java"));
        assertThat(repo).contains("final ClassAvailabilityProjection classAvailabilityProjection;",
                "var countedBefore =",
                "classAvailabilityProjection.apply(countedBefore, domain);",
                "bookingsByStatusProjection.apply(countedBefore, domain);",
                "classAvailabilityProjection.apply(gone, null);");
        assertThat(repo.indexOf("var countedBefore")).isLessThan(repo.indexOf("var saved ="));

        var counter = flat(read(output, "ClassAvailabilityProjection.java"));
        assertThat(counter).contains(
                "for (var day = from; day.isBefore(to); day = day.plusDays(1))",
                "var id = vehicleClassId + \"|\" + cellDay;",
                "cell.booked = cell.booked + (long) sign * (row.getUnits() == null ? 0 : row.getUnits());",
                "cell.bookings = cell.bookings + (long) sign * 1;",
                "rows.findLockedById(cell.id)",
                "public void rebuild()",
                "\"modux.rebuild.classavailability\"");
        assertThat(flat(read(output, "BookingsByStatusProjection.java"))).doesNotContain("plusDays");

        assertThat(flat(read(output, "ClassAvailabilityReadModelEntityRepository.java"))).contains(
                "@Lock(LockModeType.PESSIMISTIC_WRITE)",
                "findAllByVehicleClassIdAndDayBetweenOrderByDay(String vehicleClassId, java.time.LocalDate from, java.time.LocalDate to)");
        assertThat(flat(read(output, "ClassAvailabilityReadModelCounts.java"))).contains(
                "java.util.List<ClassAvailabilityReadModel> find(String vehicleClassId, java.time.LocalDate from, java.time.LocalDate to);");
        assertThat(flat(read(output, "BookingsByStatusReadModelCounts.java"))).contains(
                "java.util.Optional<BookingsByStatusReadModel> find(String status);");
        // a counter is not a copy of the state: nothing is published for it
        assertThat(repo).doesNotContain("publishState");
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
