package com.codegenesis.platform.version;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.version.SnapshotStore.Entry;
import com.codegenesis.platform.version.SnapshotStore.Snapshot;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Direction is always from the comparison base to the selected revision. */
public final class VersionDiff {
    public record FileChange(String fileKey, String path, String kind, Long fromSize, Long toSize) {}
    public record Summary(List<FileChange> files, boolean previewChanged) {}
    public record Line(String kind, Integer before, Integer after, String text) {}
    public record Details(List<Line> lines, String note) {}

    private VersionDiff() {}

    public static Summary compare(Snapshot a, Snapshot b) {
        var left = a.manifest().source();
        var right = b.manifest().source();
        var names = new TreeSet<>(left.keySet());
        names.addAll(right.keySet());
        List<FileChange> files = new ArrayList<>();
        for (String name : names) {
            Entry old = left.get(name), next = right.get(name);
            if (Objects.equals(old, next)) continue;
            String kind = old == null ? "ADD" : next == null ? "DELETE" : "MODIFY";
            String key = SnapshotStore.hash(name.getBytes(StandardCharsets.UTF_8));
            files.add(new FileChange(key, name, kind, old == null ? null : old.size(), next == null ? null : next.size()));
        }
        return new Summary(files, !a.manifest().preview().equals(b.manifest().preview()));
    }

    public static Details file(Snapshot a, Snapshot b, String key) {
        FileChange file = compare(a, b).files().stream().filter(f -> f.fileKey.equals(key)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_ERROR, "文件不在差异清单中"));
        if ((file.fromSize != null && file.fromSize > 262144) || (file.toSize != null && file.toSize > 262144)) {
            return new Details(List.of(), "文件超过 256 KiB，仅展示大小变化");
        }
        try {
            return lines(read(a, file.path), read(b, file.path));
        } catch (CharacterCodingException e) {
            return new Details(List.of(), "二进制或非 UTF-8 文件，仅展示大小变化");
        } catch (IOException e) {
            throw SnapshotStore.damaged();
        }
    }

    private static List<String> read(Snapshot s, String path) throws IOException {
        Entry e = s.manifest().source().get(path);
        if (e == null) return List.of();
        byte[] bytes = Files.readAllBytes(s.source().resolve(path));
        if (!e.hash().equals(SnapshotStore.hash(bytes))) throw SnapshotStore.damaged();
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (text.indexOf(0) >= 0) throw new CharacterCodingException();
        return text.lines().toList();
    }

    /** Bound the LCS matrix, including for a single edit in a long file. */
    static Details lines(List<String> a, List<String> b) {
        int start = 0, m = a.size(), n = b.size();
        if (Math.max(m, n) > 5000) return new Details(List.of(), "文件超过 5000 行，仅展示摘要");
        while (start < m && start < n && a.get(start).equals(b.get(start))) start++;
        while (m > start && n > start && a.get(m - 1).equals(b.get(n - 1))) { m--; n--; }
        if (start == m && start == n) return new Details(List.of(), "文本行内容相同，请检查换行符或空文件变化");
        if ((long) (m - start) * (n - start) > 4_000_000) return new Details(List.of(), "改动范围过大，仅展示摘要");
        short[][] lcs = new short[m - start + 1][n - start + 1];
        for (int i = m - 1; i >= start; i--) {
            for (int j = n - 1; j >= start; j--) {
                int x = i - start, y = j - start;
                lcs[x][y] = (short) (a.get(i).equals(b.get(j)) ? lcs[x + 1][y + 1] + 1
                        : Math.max(lcs[x + 1][y], lcs[x][y + 1]));
            }
        }
        List<Line> result = new ArrayList<>();
        for (int k = Math.max(0, start - 3); k < start; k++) result.add(new Line("KEEP", k + 1, k + 1, a.get(k)));
        int i = start, j = start;
        while (i < m || j < n) {
            if (i < m && j < n && a.get(i).equals(b.get(j))) {
                result.add(new Line("KEEP", i + 1, j + 1, a.get(i++)));
                j++;
            } else if (j == n || (i < m && lcs[i - start + 1][j - start] >= lcs[i - start][j - start + 1])) {
                result.add(new Line("DELETE", i + 1, null, a.get(i++)));
            } else {
                result.add(new Line("ADD", null, j + 1, b.get(j++)));
            }
        }
        for (int k = 0; k < 3 && m + k < a.size(); k++) {
            result.add(new Line("KEEP", m + k + 1, n + k + 1, a.get(m + k)));
        }
        return new Details(result, null);
    }
}
