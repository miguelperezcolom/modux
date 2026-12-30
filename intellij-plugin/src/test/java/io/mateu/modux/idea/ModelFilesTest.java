package io.mateu.modux.idea;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.io.IOException;
import java.util.List;

/**
 * The Java half of the bridge, over a real IDE virtual file system.
 *
 * <p>Everything the editor knows about the repository arrives through these five operations, so
 * this is where "the plugin can read and write a model" is actually established. What it cannot
 * cover is the webview drawing — see {@link EditorResourcesTest} for the part of that which is
 * testable without a screen.
 */
public class ModelFilesTest extends BasePlatformTestCase {

    private VirtualFile root;
    private ModelFiles files;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        root = myFixture.getTempDirFixture().findOrCreateDir("modux");
        files = new ModelFiles(getProject(), root);
    }

    public void testListsOnlyTheFilesOfADirectory() throws IOException {
        write("aggregates/booking.yaml", "id: booking");
        write("aggregates/room.yaml", "id: room");
        write("boundedContexts/reservas.yaml", "id: reservas");

        assertEquals(List.of("booking.yaml", "room.yaml"), sorted(files.list("aggregates")));
    }

    public void testListingAnAbsentDirectoryIsEmptyRatherThanAnError() {
        assertEquals(List.of(), files.list("nothingHere"));
    }

    public void testReadsBackWhatItWrote() throws IOException {
        write("aggregates/booking.yaml", "id: booking\nname: Booking\n");

        assertEquals("id: booking\nname: Booking\n", files.read("aggregates/booking.yaml"));
    }

    /** Another program writes in the model: the VFS does not know yet, and a save must not write over it. */
    public void testAFreshReadSeesWhatAnotherProgramWrote() throws IOException {
        var folder = com.intellij.openapi.util.io.FileUtil.createTempDirectory("modux", "outside").toPath();
        var booking = folder.resolve("aggregates/booking.yaml");
        java.nio.file.Files.createDirectories(booking.getParent());
        java.nio.file.Files.writeString(booking, "id: booking");
        var onDisk = new ModelFiles(getProject(),
                com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(folder));
        assertEquals("id: booking", onDisk.read("aggregates/booking.yaml"));

        java.nio.file.Files.writeString(booking, "id: booking\nname: Changed outside");
        java.nio.file.Files.writeString(folder.resolve("aggregates/room.yaml"), "id: room");
        assertEquals("id: booking", onDisk.read("aggregates/booking.yaml"));

        onDisk.refresh("aggregates/booking.yaml");
        assertEquals("id: booking\nname: Changed outside", onDisk.read("aggregates/booking.yaml"));
        onDisk.refresh("aggregates/room.yaml");
        assertTrue(onDisk.exists("aggregates/room.yaml"));
        java.nio.file.Files.delete(booking);
        onDisk.refresh("");
        assertFalse(onDisk.exists("aggregates/booking.yaml"));
    }

    public void testReadingAnAbsentFileFails() {
        assertThrows(IOException.class, () -> files.read("aggregates/ghost.yaml"));
    }

    public void testExistsAnswersForBothFilesAndTheirAbsence() throws IOException {
        write("index.yaml", "formatVersion: 1");

        assertTrue(files.exists("index.yaml"));
        assertFalse(files.exists("index.yml"));
    }

    /** A brand-new element type has no directory yet; the first write has to make one. */
    public void testWritingCreatesTheDirectoriesOnTheWay() throws IOException {
        files.write(List.of(new ModelFiles.FileWrite("contextMapRelations/rel-a.yaml", "id: rel-a")), List.of());

        assertTrue(files.exists("contextMapRelations/rel-a.yaml"));
        assertEquals("id: rel-a", files.read("contextMapRelations/rel-a.yaml"));
    }

    /** A diagram snapshot is three folders down, next to the records of the changes. */
    public void testASnapshotOfADiagramIsWrittenListedAndReadInItsNestedFolder() throws IOException {
        write("changes/customers.yaml", "why: agreed");
        var folder = "changes/diagrams/3f2a";
        assertEquals(List.of(), files.list(folder));

        files.write(List.of(new ModelFiles.FileWrite(folder + "/v1.0.json", "{\"format\": 1}")), List.of());
        files.write(List.of(new ModelFiles.FileWrite(folder + "/v1.1.json", "{\"format\": 1}")), List.of());

        assertEquals(List.of("v1.0.json", "v1.1.json"), sorted(files.list(folder)));
        assertEquals("{\"format\": 1}", files.read(folder + "/v1.0.json"));
        assertEquals(List.of("customers.yaml"), sorted(files.list("changes")));
    }

    public void testAWriteAndADeleteTravelInTheSameBatch() throws IOException {
        write("aggregates/old.yaml", "id: old");

        files.write(
                List.of(new ModelFiles.FileWrite("aggregates/new.yaml", "id: new")),
                List.of("aggregates/old.yaml"));

        assertTrue(files.exists("aggregates/new.yaml"));
        assertFalse(files.exists("aggregates/old.yaml"));
    }

    /** The write rule of §4.5: touch what changed, leave the rest of the tree alone. */
    public void testWritingOneElementLeavesEveryOtherFileUntouched() throws IOException {
        write("aggregates/booking.yaml", "id: booking");
        write("aggregates/room.yaml", "id: room");
        var untouched = root.findFileByRelativePath("aggregates/room.yaml");
        assertNotNull(untouched);
        var stampBefore = untouched.getModificationStamp();

        files.write(List.of(new ModelFiles.FileWrite("aggregates/booking.yaml", "id: booking\nname: B")), List.of());

        assertEquals(stampBefore, untouched.getModificationStamp());
    }

    public void testDeletingSomethingAlreadyGoneIsNotAnError() throws IOException {
        files.write(List.of(), List.of("aggregates/ghost.yaml"));
    }

    public void testAnEmptyBatchDoesNothingAtAll() throws IOException {
        files.write(List.of(), List.of());
    }

    private void write(String path, String content) throws IOException {
        WriteAction.runAndWait(() -> {
            var separator = path.lastIndexOf('/');
            var directory = root;
            if (separator > 0) {
                for (var segment : path.substring(0, separator).split("/")) {
                    var child = directory.findChild(segment);
                    directory = child != null ? child : directory.createChildDirectory(this, segment);
                }
            }
            var name = path.substring(separator + 1);
            var file = directory.findChild(name);
            if (file == null) file = directory.createChildData(this, name);
            file.setBinaryContent(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        });
    }

    private static List<String> sorted(List<String> names) {
        return names.stream().sorted().toList();
    }
}
