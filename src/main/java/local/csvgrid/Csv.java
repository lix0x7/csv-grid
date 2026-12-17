package local.csvgrid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

// IDEA Document 已将文件换行统一为 LF。保留各字段的原始写法，只编码改过的值。
final class Csv {
    private static final int PAGE = 512;
    private final String[][] pages;
    private final int[] offsets;
    final int rows;
    final int columns;
    final boolean multiline;
    final boolean trailingLf;

    private Csv(String[][] pages, int[] offsets, int rows, int columns, boolean multiline, boolean trailingLf) {
        this.pages = pages;
        this.offsets = offsets;
        this.rows = rows;
        this.columns = columns;
        this.multiline = multiline;
        this.trailingLf = trailingLf;
    }

    static Csv parse(String text) {
        var pages = new ArrayList<String[]>();
        var offsets = new int[16];
        int start = 0, rows = 0, columns = 1, width = 0;
        boolean multiline = false;
        for (int i = 0; ; i++) {
            if ((rows & 1023) == 0) checkCancelled();
            int end = fieldEnd(text, i);
            if (++width > 16384) throw new IllegalArgumentException("列数超过 16384，请使用文本编辑器");
            if (end < text.length() && text.charAt(end) == ',') {
                i = end;
                continue;
            }
            if (rows % PAGE == 0) {
                if (pages.size() == offsets.length) offsets = Arrays.copyOf(offsets, offsets.length * 2);
                offsets[pages.size()] = start;
                pages.add(new String[PAGE]);
            }
            String raw = text.substring(start, end);
            pages.getLast()[rows++ % PAGE] = raw;
            multiline |= raw.indexOf('\n') >= 0;
            columns = Math.max(columns, width);
            width = 0;
            if (end + 1 >= text.length()) break;
            start = end + 1;
            i = end;
        }
        return new Csv(pages.toArray(String[][]::new), Arrays.copyOf(offsets, pages.size()),
                rows, columns, multiline, text.endsWith("\n"));
    }

    static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    // 跳过引号内的分隔符、换行及转义双引号，遇到歧义时禁止表格写回。
    private static int fieldEnd(String s, int start) {
        int i = start;
        if (i < s.length() && s.charAt(i) == '"') {
            while (true) {
                int quote = s.indexOf('"', i + 1);
                if (quote == -1) throw new IllegalArgumentException("双引号未闭合，请在文本中修复（位置 " + (start + 1) + "）");
                i = quote + 1;
                if (i == s.length() || s.charAt(i) != '"') break;
            }
            if (i < s.length() && s.charAt(i) != ',' && s.charAt(i) != '\n')
                throw new IllegalArgumentException("引号后缺少分隔符（位置 " + (i + 1) + "）");
        } else {
            while (i < s.length() && s.charAt(i) != ',' && s.charAt(i) != '\n') i++;
        }
        return i;
    }

    String row(int r) {
        return pages[r / PAGE][r % PAGE];
    }

    int offset(int r) {
        int offset = offsets[r / PAGE];
        for (int i = r - r % PAGE; i < r; i++) offset += row(i).length() + 1;
        return offset;
    }

    // 单元格编辑只复制当前页和页索引，后台筛选仍可安全读取旧快照。
    Csv replaceRow(int r, String raw) {
        var copy = pages.clone();
        copy[r / PAGE] = copy[r / PAGE].clone();
        copy[r / PAGE][r % PAGE] = raw;
        int[] starts = offsets.clone();
        int delta = raw.length() - row(r).length();
        for (int i = r / PAGE + 1; i < starts.length; i++) starts[i] += delta;
        return new Csv(copy, starts, rows, columns, multiline || raw.indexOf('\n') >= 0, trailingLf);
    }

    static String decode(String raw) {
        return raw.startsWith("\"") ? raw.substring(1, raw.length() - 1).replace("\"\"", "\"") : raw;
    }

    static String encode(String value) {
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0 && value.indexOf('\n') < 0) return value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    String[] fields(int r, boolean decoded) {
        String s = row(r);
        var values = new ArrayList<String>();
        for (int start = 0; start <= s.length();) {
            int end = fieldEnd(s, start);
            String field = s.substring(start, end);
            values.add(decoded ? decode(field) : field);
            start = end + 1;
        }
        return values.toArray(String[]::new);
    }

    String value(int r, int col) {
        String s = row(r);
        for (int start = 0, c = 0; start <= s.length(); c++) {
            int end = fieldEnd(s, start);
            if (c == col) return decode(s.substring(start, end));
            start = end + 1;
        }
        return "";
    }

    boolean matches(int r, int col, String needle) {
        if (needle.isEmpty()) return true;
        if (col >= 0) return contains(value(r, col), needle);
        String s = row(r);
        if (needle.indexOf(',') < 0 && needle.indexOf('"') < 0) return contains(s, needle);
        for (String field : fields(r, true)) if (contains(field, needle)) return true;
        return false;
    }

    private static boolean contains(String s, String needle) {
        for (int i = 0; i <= s.length() - needle.length(); i++) {
            if (s.regionMatches(true, i, needle, 0, needle.length())) return true;
        }
        return false;
    }

    record Patch(int start, int end, String text) {}

    Patch edit(int r, int col, String value) {
        String s = row(r);
        int start = 0, c = 0;
        while (c < col) {
            int end = fieldEnd(s, start);
            if (end == s.length()) {
                return new Patch(end, end, ",".repeat(col - c) + encode(value));
            }
            start = end + 1;
            c++;
        }
        int end = fieldEnd(s, start);
        String raw = encode(value);
        if (raw.isEmpty() && start == 0 && end == s.length()) raw = "\"\"";
        return new Patch(start, end, raw);
    }

    Patch moveRow(int from, int to) {
        int first = Math.min(from, to), last = Math.max(from, to);
        var out = new StringBuilder();
        for (int i = first; i <= last; i++) {
            if (i > first) out.append('\n');
            int source = i == to ? from : i + Integer.signum(to - from);
            out.append(movedValue(source, i));
        }
        return new Patch(offset(first), offset(last) + row(last).length(), out.toString());
    }

    String movedValue(int source, int dest) {
        String raw = row(source);
        // 无末尾换行的文件若以空记录结束，需显式写出空字段。
        return raw.isEmpty() && dest == rows - 1 && !trailingLf ? "\"\"" : raw;
    }

    String moveColumn(int from, int to) {
        var out = new StringBuilder();
        for (int r = 0; r < rows; r++) {
            if ((r & 1023) == 0) checkCancelled();
            String[] fields = fields(r, false);
            int last = Math.max(from, to);
            if (fields.length <= last) {
                int old = fields.length;
                fields = Arrays.copyOf(fields, last + 1);
                Arrays.fill(fields, old, fields.length, "");
            }
            String moving = fields[from];
            if (from < to) System.arraycopy(fields, from + 1, fields, from, to - from);
            else System.arraycopy(fields, to, fields, to + 1, from - to);
            fields[to] = moving;
            out.append(String.join(",", fields));
            if (r + 1 < rows || trailingLf) out.append('\n');
        }
        return out.toString();
    }

    String reorder(int[] order, int first) {
        if (order.length != rows - first) throw new IllegalArgumentException("请先清空筛选");
        var out = new StringBuilder();
        for (int i = 0; i < rows; i++) {
            if ((i & 1023) == 0) checkCancelled();
            out.append(movedValue(i < first ? i : order[i - first], i));
            if (i + 1 < rows || trailingLf) out.append('\n');
        }
        return out.toString();
    }
}
