package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real Git, real conflicts: two branches, one change in each. */
class MergeMojoTest {

    private static final String CONTEXT = "modux/boundedContexts/lending.yaml";
    private static final String MODEL = "modux/models/loan.yaml";

    @TempDir
    Path repo;

    private final List<String> said = new ArrayList<>();

    /** The cases of the editor: both have to merge the same way. */
    @TestFactory
    Stream<DynamicTest> mergesLikeTheEditor() throws Exception {
        var cases = new ObjectMapper().readValue(
                Path.of("../editor/src/store/__tests__/merge-cases.json").toFile(), Map[].class);
        return Stream.of(cases).map(c -> DynamicTest.dynamicTest((String) c.get("name"), () -> {
            var mine = new ModelMerge(ModelMerge.Side.MINE);
            var result = mine.merge(c.get("base"), c.get("mine"), c.get("theirs"));
            assertEquals(c.getOrDefault("clashes", List.of()), mine.clashes().stream().map(x -> String.join("/", x.path())).toList());
            assertEquals(c.get(c.containsKey("clashes") ? "keepMine" : "merged"), result);
            if (c.containsKey("clashes")) assertEquals(c.get("keepTheirs"),
                    new ModelMerge(ModelMerge.Side.THEIRS).merge(c.get("base"), c.get("mine"), c.get("theirs")));
        }));
    }

    @Test
    void finishesTheMergeGitLeftAndStagesIt() throws Exception {
        start();
        branch("theirs", () -> {
            write(CONTEXT, "id: lending\nname: Lending\naggregateIds:\n  - loan\n  - member\n");
            write("modux/aggregates/member.yaml", "id: member\nname: Member\n");
            write("views/all.modux-view.yaml", view("loan", 0, "member", 300));
        });
        branch("mine", () -> {
            write(CONTEXT, "id: lending\nname: Lending\naggregateIds:\n  - loan\n  - tool\n");
            write("modux/aggregates/tool.yaml", "id: tool\nname: Tool\n");
            write("views/all.modux-view.yaml", view("loan", 0, "tool", 600));
        });
        assertEquals(1, git("merge", "-q", "theirs"));
        merge(null);
        assertEquals("id: lending\nname: Lending\naggregateIds:\n  - loan\n  - tool\n  - member\n", read(CONTEXT));
        assertTrue(read("views/all.modux-view.yaml").contains("x: 300") && read("views/all.modux-view.yaml").contains("x: 600"));
        assertEquals("", output("ls-files", "-u"));
        assertEquals("", output("diff", "--name-only")); // everything is staged, and nothing is committed
        assertTrue(Files.exists(repo.resolve(".git/MERGE_HEAD")));
    }

    @Test
    void leavesToAPersonWhatBothChanged() throws Exception {
        start();
        branch("theirs", () -> write(MODEL, loan("date", "  - id: f2\n    name: notes\n")));
        branch("mine", () -> write(MODEL, loan("number", "")));
        git("merge", "-q", "theirs");
        var before = read(MODEL);
        assertThrows(MojoFailureException.class, () -> merge(null));
        assertTrue(said.contains("Modux: " + MODEL + ": Loan › fields › due › type: mine «number», theirs «date»"), said.toString());
        assertEquals(before, read(MODEL));
        assertFalse(output("ls-files", "-u").isEmpty());
        merge("mine");
        assertEquals(loan("number", "  - id: f2\n    name: notes\n"), read(MODEL));
        assertEquals("", output("ls-files", "-u"));
    }

    /** In a rebase Git calls «ours» the branch underneath: here mine is still what I did. */
    @Test
    void mineIsMineInARebaseToo() throws Exception {
        start();
        branch("theirs", () -> write(MODEL, loan("date", "")));
        branch("mine", () -> write(MODEL, loan("number", "")));
        assertEquals(1, git("rebase", "-q", "theirs"));
        merge("mine");
        assertEquals(loan("number", ""), read(MODEL));
    }

    @Test
    void anElementOneSideRemovedAndTheOtherChanged() throws Exception {
        start();
        branch("theirs", () -> git("rm", "-q", MODEL));
        branch("mine", () -> write(MODEL, loan("number", "")));
        git("merge", "-q", "theirs");
        assertThrows(MojoFailureException.class, () -> merge(null));
        merge("theirs");
        assertFalse(Files.exists(repo.resolve(MODEL)));
        assertEquals("", output("ls-files", "-u"));
    }

    @Test
    void saysWhatTheTwoSidesBreakTogether() throws Exception {
        start();
        branch("theirs", () -> {
            git("rm", "-q", "modux/aggregates/loan.yaml");
            write(CONTEXT, "id: lending\nname: Lending\naggregateIds:\n  - member\n");
            write("modux/aggregates/member.yaml", "id: member\nname: Member\n");
        });
        branch("mine", () -> {
            write(CONTEXT, "id: lending\nname: Lending\naggregateIds:\n  - loan\nuseCaseIds:\n  - lend\n");
            write("modux/useCases/lend.yaml", "id: lend\nname: Lend\nsteps:\n  - id: s1\n    name: save\n    type: SaveAggregate\n    aggregateId: loan\n");
        });
        git("merge", "-q", "theirs");
        assertThrows(MojoFailureException.class, () -> merge(null));
        assertTrue(said.stream().anyMatch(line -> line.contains("useCases/lend.aggregateId points to 'loan'")), said.toString());
        assertEquals("", output("ls-files", "-u")); // merged all the same: what is wrong is the model
    }

    @Test
    void doesNotTouchWhatIsNotOfTheModel() throws Exception {
        start();
        branch("theirs", () -> write("README.md", "theirs\n"));
        branch("mine", () -> write("README.md", "mine\n"));
        git("merge", "-q", "theirs");
        var before = read("README.md");
        merge(null);
        assertEquals(before, read("README.md"));
        assertTrue(said.stream().anyMatch(line -> line.contains("1 file(s) in conflict are not of the model")), said.toString());
    }

    /** What looks like something else in YAML stays what it was, and losing a comment is said. */
    @Test
    void writesTheSameValuesItRead() throws Exception {
        start();
        var tricky = "description: |-\n  One: two\n  # three\nquoted: \"007\"\nyes: \"true\"\nversion: 1.10\nrate: \"1.10\"\n";
        branch("theirs", () -> write(MODEL, "# why\n" + loan("string", "  - id: f2\n    name: b\n") + tricky));
        branch("mine", () -> write(MODEL, loan("string", "  - id: f3\n    name: c\n") + tricky));
        git("merge", "-q", "theirs");
        merge(null);
        var yaml = new com.fasterxml.jackson.dataformat.yaml.YAMLMapper().readTree(read(MODEL));
        assertEquals("One: two\n# three", yaml.get("description").asText());
        assertTrue(yaml.get("quoted").isTextual() && yaml.get("yes").isTextual() && yaml.get("rate").isTextual() && yaml.get("version").isNumber());
        assertTrue(read(MODEL).contains("version: 1.10"), read(MODEL));
        assertTrue(said.stream().anyMatch(line -> line.contains("had comments")), said.toString());
    }

    private interface Change { void make() throws Exception; }

    private void start() throws Exception {
        git("init", "-q", "-b", "main");
        write(CONTEXT, "id: lending\nname: Lending\naggregateIds:\n  - loan\n");
        write("modux/aggregates/loan.yaml", "id: loan\nname: Loan\n");
        write(MODEL, loan("string", ""));
        write("README.md", "start\n");
        write("views/all.modux-view.yaml", "viewId: all\nmemberIds:\n  - loan\ngeometry:\n  nodes:\n    loan:\n      x: 0\n      y: 10\n");
        commit();
    }

    private void branch(String name, Change change) throws Exception {
        git("checkout", "-q", "-b", name, "main");
        change.make();
        commit();
    }

    private void commit() throws Exception {
        git("add", "-A");
        git("commit", "-q", "-m", "x");
    }

    private void merge(String keep) throws Exception {
        said.clear();
        var mojo = MergeMojo.of(repo.resolve("modux"), keep);
        mojo.setLog(new SystemStreamLog() {
            @Override public void info(CharSequence line) { said.add(line.toString()); }
            @Override public void warn(CharSequence line) { said.add(line.toString()); }
            @Override public void error(CharSequence line) { said.add(line.toString()); }
        });
        mojo.execute();
    }

    private static String loan(String type, String more) {
        return "id: loan-model\nname: Loan\nfields:\n  - id: f1\n    name: due\n    type: " + type + "\n" + more;
    }

    private static String view(String a, int ax, String b, int bx) {
        return "viewId: all\nmemberIds:\n  - %s\n  - %s\ngeometry:\n  nodes:\n    %s:\n      x: %d\n      y: 10\n    %s:\n      x: %d\n      y: 10\n"
                .formatted(a, b, a, ax, b, bx);
    }

    private void write(String file, String content) throws Exception {
        Files.createDirectories(repo.resolve(file).getParent());
        Files.writeString(repo.resolve(file), content);
    }

    private String read(String file) throws Exception {
        return Files.readString(repo.resolve(file));
    }

    private int git(String... arguments) throws Exception {
        return run(arguments).waitFor();
    }

    private String output(String... arguments) throws Exception {
        return new String(run(arguments).getInputStream().readAllBytes());
    }

    private Process run(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("git", "-C", repo.toString(), "-c", "user.name=x", "-c", "user.email=x@x.test",
                "-c", "commit.gpgsign=false", "-c", "core.autocrlf=false"));
        command.addAll(List.of(arguments));
        return new ProcessBuilder(command).redirectErrorStream(true).start();
    }
}
