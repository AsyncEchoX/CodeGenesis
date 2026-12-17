package com.codegenesis.platform.version;

import com.codegenesis.platform.core.builder.VueProjectBuilder;
import com.codegenesis.platform.exception.BusinessException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SnapshotStoreTest {
    @TempDir Path root;
    private SnapshotStore store;
    private VueProjectBuilder builder;

    private SnapshotStore.Snapshot seal(long id, long operation, String type) throws IOException {
        return store.seal(id, operation, type, key -> {});
    }

    @BeforeEach
    void setup() {
        builder = mock(VueProjectBuilder.class);
        store = new SnapshotStore(root.toString(), builder);
    }

    @Test
    void snapshotsAreDeduplicatedIsolatedAndVerified() throws IOException {
        var dir = store.prepare(30, 10, null);
        Files.writeString(dir.resolve("index.html"), "<html>one</html>");
        Files.writeString(dir.resolve(".env.local"), "ignored");
        Files.writeString(Files.createDirectories(dir.resolve("node_modules")).resolve("tmp"), "ignored");
        var first = seal(30, 10, "html");
        assertEquals(Set.of("index.html"), first.manifest().source().keySet());
        var copy = store.prepare(30, 11, first.source());
        assertEquals(first.key(), seal(30, 11, "html").key());
        Files.writeString(copy.resolve("index.html"), "<html>changed</html>");
        assertEquals("<html>one</html>", Files.readString(first.source().resolve("index.html")));
        Files.delete(first.preview().resolve("index.html"));
        assertThrows(BusinessException.class, () -> store.read(30, first.key(), true));
        assertThrows(BusinessException.class, () -> store.read(31, first.key(), false));
    }

    @Test
    void rejectsIncompleteDocumentsAndMissingAssets() throws IOException {
        for (String html : List.of("the model did not provide code", "<html><body>unfinished",
                "<html><script src='missing.js'></script></html>", "```html\n<html>unfinished</html>")) {
            int op = html.length();
            Files.writeString(store.prepare(25, op, null).resolve("index.html"), html);
            assertThrows(BusinessException.class, () -> seal(25, op, "html"));
        }
    }

    @Test
    void vueBuildCannotUsePreviousArtifactsOrModifySavedSource() throws IOException {
        var dir = store.prepare(30, 10, null);
        Files.writeString(dir.resolve("package.json"), "{}");
        Files.writeString(Files.createDirectories(dir.resolve("dist")).resolve("index.html"), "<html>stale</html>");
        when(builder.checkProject(anyString(), any())).thenReturn(new VueProjectBuilder.Result(false, true, "构建失败"));
        assertThrows(BusinessException.class, () -> seal(30, 10, "vue_project"));
        store.prepare(30, 11, dir);
        when(builder.checkProject(anyString(), any())).thenAnswer(call -> {
            Path build = Path.of(call.<String>getArgument(0));
            assertFalse(Files.exists(build.resolve("dist")));
            Files.writeString(build.resolve("package.json"), "overwritten");
            Files.writeString(Files.createDirectories(build.resolve("dist")).resolve("index.html"), "<html>valid</html>");
            return new VueProjectBuilder.Result(true, false, "通过");
        });
        var good = seal(30, 11, "vue_project");
        assertEquals("{}", Files.readString(good.source().resolve("package.json")));
        assertEquals("<html>valid</html>", Files.readString(good.preview().resolve("index.html")));
        assertEquals(Set.of("package.json"),good.manifest().source().keySet());
    }

    @Test
    void binaryAndLargeChangesAreOnlySummarized() throws IOException {
        var dir = store.prepare(20, 10, null);
        Files.writeString(dir.resolve("index.html"), "<html>base</html>");
        var first = seal(20, 10, "html");
        var edited = store.prepare(20, 11, first.source());
        Files.write(edited.resolve("small.bin"), new byte[]{0,1,2});
        Files.write(edited.resolve("large.bin"), new byte[262145]);
        var next = seal(20, 11, "html");
        var diff = VersionDiff.compare(first, next);
        assertEquals(2, diff.files().size());
        diff.files().forEach(f -> assertNotNull(VersionDiff.file(first, next, f.fileKey()).note()));
        assertThrows(BusinessException.class, () -> VersionDiff.file(first, next, "../manifest.json"));
    }

    @Test
    void diffDirectionNumbersAndLimits() {
        var details = VersionDiff.lines(List.of("a","old","b"), List.of("a","new","b"));
        assertEquals(List.of("KEEP","DELETE","ADD","KEEP"), details.lines().stream().map(VersionDiff.Line::kind).toList());
        assertEquals(2, details.lines().get(1).before());
        assertEquals(2, details.lines().get(2).after());
        assertTrue(VersionDiff.lines(List.of(),Collections.nCopies(5001, "large")).lines().isEmpty());
    }
}
