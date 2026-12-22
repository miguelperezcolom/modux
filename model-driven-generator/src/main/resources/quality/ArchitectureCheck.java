import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * The layering Modux promises for a generated service, checked with ArchUnit on its compiled classes.
 *
 * <p>A generated service has one package per bounded context ({@code <base>.<context>}), each with
 * {@code domain}, {@code application} and {@code infra} (hexagonal: the domain depends on nothing
 * else, the application only on the domain and its own ports, the adapters in {@code infra}).
 * Rules, per bounded context:
 * <ol>
 *   <li>domain-is-pure: the domain depends neither on the application, nor on the adapters, nor on
 *       Spring, JPA or the web;</li>
 *   <li>application-without-adapters: the application never uses an adapter ({@code infra});</li>
 *   <li>inbound-not-outbound: an inbound adapter ({@code infra.in}) never calls an outbound one
 *       ({@code infra.out}) directly, only through the application. Two exceptions by design: a
 *       projection ({@code infra.in.projection}) writes its read model, and a subscription asks the
 *       inbox ({@code infra.out.inbox}) whether a message was already processed;</li>
 *   <li>contexts-are-isolated: no bounded context uses the classes of another one (they talk through
 *       their APIs and events, which the generator wires in the adapters of the application module).</li>
 * </ol>
 * And for the whole service: custom-zone-implements-ports — the custom zone ({@code <base>.custom})
 * implements the hooks and ports the generator leaves open (interfaces, some of them adapter-side), and
 * never uses an adapter's classes.
 *
 * <p>Run with Java 21 as a single-file program, ArchUnit and SLF4J on the class path:
 * {@code java -cp archunit.jar:slf4j-api.jar ArchitectureCheck.java <base package> <classes dir>...}.
 * Exit code 1, with each violation, rule and bounded context named, when a rule is broken.
 */
public class ArchitectureCheck {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: ArchitectureCheck <base package> <classes dir>...");
            System.exit(2);
        }
        var base = args[0];
        var dirs = new ArrayList<Path>();
        for (int i = 1; i < args.length; i++) if (Files.isDirectory(Path.of(args[i]))) dirs.add(Path.of(args[i]));
        JavaClasses classes = new ClassFileImporter().importPaths(dirs);
        System.out.println("base " + base);
        var contexts = contexts(classes, base);
        var rules = new ArrayList<ArchRule>();
        for (var context : contexts) {
            var pkg = base + "." + context;
            rules.add(noClasses().that().resideInAPackage(pkg + ".domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(pkg + ".application..", pkg + ".infra..",
                            "org.springframework..", "jakarta.persistence..", "jakarta.servlet..", "org.hibernate..")
                    .as("domain-is-pure [" + context + "]: the domain depends on no application, adapter or framework class")
                    .allowEmptyShould(true));
            rules.add(noClasses().that().resideInAPackage(pkg + ".application..")
                    .should().dependOnClassesThat().resideInAPackage(pkg + ".infra..")
                    .as("application-without-adapters [" + context + "]: the application uses no adapter")
                    .allowEmptyShould(true));
            // projections (an event in, a read-model row out) are adapters on both ends by design, and a
            // subscription asks the inbox whether it has seen a message before: both are allowed
            rules.add(noClasses().that().resideInAPackage(pkg + ".infra.in..")
                    .and().resideOutsideOfPackage(pkg + ".infra.in.projection..")
                    .should().dependOnClassesThat(resideInAPackage(pkg + ".infra.out..")
                            .and(resideOutsideOfPackage(pkg + ".infra.out.inbox..")))
                    .as("inbound-not-outbound [" + context + "]: inbound adapters reach outbound ones only through the application")
                    .allowEmptyShould(true));
            var others = contexts.stream().filter(c -> !c.equals(context)).map(c -> base + "." + c + "..").toArray(String[]::new);
            if (others.length > 0) {
                rules.add(noClasses().that().resideInAPackage(pkg + "..")
                        .should().dependOnClassesThat().resideInAnyPackage(others)
                        .as("contexts-are-isolated [" + context + "]: no class of another bounded context is used")
                        .allowEmptyShould(true));
            }
        }
        // the custom zone implements the hooks the generator leaves open (some are adapter-side interfaces,
        // such as an event-sourced aggregate's persistence hook); it never uses an adapter's classes
        rules.add(noClasses().that().resideInAPackage(base + ".custom..")
                .should().dependOnClassesThat(resideInAPackage(base + ".*.infra..")
                        .and(com.tngtech.archunit.base.DescribedPredicate.not(com.tngtech.archunit.core.domain.JavaClass.Predicates.INTERFACES)))
                .as("custom-zone-implements-ports: the custom zone uses no adapter of a bounded context")
                .allowEmptyShould(true));
        var failed = 0;
        for (var rule : rules) {
            EvaluationResult result = rule.evaluate(classes);
            if (result.hasViolation()) {
                failed++;
                System.out.println("FAIL " + rule.getDescription());
                result.getFailureReport().getDetails().forEach(d -> System.out.println("     " + d));
            } else {
                System.out.println("ok   " + rule.getDescription());
            }
        }
        System.out.println(rules.size() + " rules, " + failed + " broken, contexts " + contexts);
        System.exit(failed == 0 ? 0 : 1);
    }

    /** The bounded contexts: the packages right under the base that have a domain or an application. */
    static List<String> contexts(JavaClasses classes, String base) {
        var out = new TreeSet<String>();
        for (var c : classes) {
            var p = c.getPackageName();
            if (!p.startsWith(base + ".")) continue;
            var rest = p.substring(base.length() + 1).split("\\.");
            if (rest.length >= 2 && (rest[1].equals("domain") || rest[1].equals("application"))
                    && !rest[0].equals("infra") && !rest[0].equals("application") && !rest[0].equals("domain")) {
                out.add(rest[0]);
            }
        }
        return List.copyOf(out);
    }
}
