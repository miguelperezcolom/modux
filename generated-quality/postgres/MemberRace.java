import com.example.lending.LendingApplication;
import com.example.lending.application.BusinessRuleException;
import com.example.lending.lending.application.usecases.member.create.CreateMemberCommand;
import com.example.lending.lending.application.usecases.member.create.CreateMemberUseCase;
import com.example.lending.lending.application.usecases.member.update.UpdateMemberCommand;
import com.example.lending.lending.application.usecases.member.update.UpdateMemberUseCase;
import com.example.lending.lending.infra.out.persistence.MemberEntityRepository;
import org.springframework.boot.SpringApplication;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** External probe compiled against the generated application and its runtime dependencies. */
public class MemberRace {
    record Row(String name, long version) {}

    static Row read(JdbcTemplate sql, String id) {
        return sql.queryForObject("select col_name, row_version from member_entity where id = ?",
                (rs, i) -> new Row(rs.getString(1), rs.getLong(2)), Long.valueOf(id));
    }

    static void expect(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    static boolean write(TransactionTemplate tx, UpdateMemberUseCase update, UpdateMemberCommand command,
                         CyclicBarrier bothEdited) {
        try {
            tx.executeWithoutResult(status -> {
                update.handle(command);
                // Both writers must have passed the application version check before either commits.
                try {
                    bothEdited.await(15, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError("The transactions failed to overlap", e);
                }
            });
            return true;
        } catch (OptimisticLockingFailureException expected) {
            return false;
        }
    }

    static class InjectedFailure extends RuntimeException {}

    public static void main(String[] args) throws Exception {
        try (var app = SpringApplication.run(LendingApplication.class, "--server.port=0",
                "--server.address=127.0.0.1", "--spring.jpa.show-sql=false")) {
            var sql = new JdbcTemplate(app.getBean(DataSource.class));
            expect("postgresql", sql.queryForObject("select lower(split_part(version(), ' ', 1))", String.class));
            var tx = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
            var update = app.getBean(UpdateMemberUseCase.class);
            var id = app.getBean(CreateMemberUseCase.class).handle(new CreateMemberCommand("A", "Original"));
            expect(new Row("Original", 0), read(sql, id));

            var first = new UpdateMemberCommand(id, "A", "First", 0L);
            var second = new UpdateMemberCommand(id, "A", "Second", 0L);
            var bothEdited = new CyclicBarrier(2);
            UpdateMemberCommand committed;
            try (var workers = Executors.newFixedThreadPool(2)) {
                var a = workers.submit(() -> write(tx, update, first, bothEdited));
                var b = workers.submit(() -> write(tx, update, second, bothEdited));
                boolean firstWon = a.get(30, TimeUnit.SECONDS);
                expect(!firstWon, b.get(30, TimeUnit.SECONDS));
                committed = firstWon ? first : second;
            }
            var winner = new Row(committed.name(), 1);
            expect(winner, read(sql, id));

            try {
                update.handle(committed);
                throw new AssertionError("Accepted stale revision");
            } catch (BusinessRuleException expected) {
                expect(BusinessRuleException.Kind.CONFLICT, expected.kind());
            }
            expect(winner, read(sql, id));

            try {
                tx.executeWithoutResult(status -> {
                    update.handle(new UpdateMemberCommand(id, "A", "Transient", 1L));
                    app.getBean(MemberEntityRepository.class).flush();
                    expect(new Row("Transient", 2), read(sql, id));
                    throw new InjectedFailure();
                });
                throw new AssertionError("Injected failure was swallowed");
            } catch (InjectedFailure expected) {
                expect(winner, read(sql, id));
            }
            System.out.println("PASS PostgreSQL: one writer committed, stale edit rejected, flushed edit rolled back");
        }
    }
}
