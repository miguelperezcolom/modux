package io.mateu.modux.idea;

import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/** Use a real local filesystem: direct NIO writes are invisible to a cached IDE directory. */
public class CatalogRefreshTest extends BasePlatformTestCase {
    private Path repos;
    private VirtualFile catalog;

    @Override protected void setUp() throws Exception {
        super.setUp();
        var dir = Files.createTempDirectory("modux-refresh").toRealPath();
        Disposer.register(getTestRootDisposable(), () -> FileUtil.delete(dir.toFile()));
        repos = dir;
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), dir.toString());
        var here = Files.createDirectories(repos.resolve("here/.modux"));
        catalog = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(here);
        assertNotNull(catalog);
    }

    public void testNewReferencesResolveWithoutAnIdeWideRefresh() throws Exception {
        for (String name : new String[]{"absolute", "relative", "inferred"}) {
            var root = repos.resolve(name);
            var git = "git@example.invalid:org/" + name + ".git";
            String path = switch (name) {
                case "absolute" -> root.toString();
                case "relative" -> "../../" + name;
                default -> null;
            };
            assertNull(ReferencedProjects.locate(catalog, git, path));
            var hidden = Files.createDirectories(root.resolve(".modux"));
            assertEquals(hidden, ReferencedProjects.locate(catalog, git, path).toNioPath());
            var model = Files.createDirectories(root.resolve("modux/projects")).getParent();
            assertEquals(model, ReferencedProjects.locate(catalog, git, path).toNioPath());
        }
    }

    public void testOnlyExternalEventsForThisModelCount() throws Exception {
        var path = Files.writeString(catalog.toNioPath().resolve("model.yaml"), "id: x");
        var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertNotNull(file);
        assertTrue(CatalogRefresh.affects(catalog, new VFileContentChangeEvent(VFileEvent.REFRESH_REQUESTOR, file, 1, 2)));
        assertFalse(CatalogRefresh.affects(catalog, new VFileContentChangeEvent(this, file, 1, 2)));
        var elsewhere = Files.createDirectories(repos.resolve("here/.modux-copy"));
        var outside = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(elsewhere);
        assertNotNull(outside);
        assertFalse(CatalogRefresh.affects(outside, new VFileContentChangeEvent(VFileEvent.REFRESH_REQUESTOR, file, 1, 2)));
    }

    public void testRefreshBatchesReachTheOpenViewOnce() throws Exception {
        var files = new ModelFiles(getProject(), catalog);
        var bucket = Files.createDirectories(catalog.toNioPath().resolve("requirements"));
        Files.writeString(bucket.resolve("0.yaml"), "id: req0");
        assertEquals(1, files.list("requirements").size());
        var count = new AtomicInteger();
        var loaded = new CompletableFuture<Integer>();
        CatalogRefresh.watch(catalog, getTestRootDisposable(), () -> loaded.complete(count.incrementAndGet()));
        Files.writeString(bucket.resolve("0.yaml"), "id: req0\nname: Changed");
        for (int i = 1; i < 9; i++) Files.writeString(bucket.resolve(i + ".yaml"), "id: req" + i);
        VfsUtil.markDirtyAndRefresh(false, true, true, catalog);
        assertEquals(1, PlatformTestUtil.waitForFuture(loaded, 5000).intValue());
        assertEquals(9, files.list("requirements").size());
        assertTrue(files.read("requirements/0.yaml").contains("Changed"));
        assertEquals(1, count.get());
    }
}
