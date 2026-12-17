package local.csvgrid;

import javax.swing.*;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

public final class GridTest {
    private static void eq(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) throws Exception {
        Csv data = Csv.parse("name,note,age\nA,\"one,\n\"\"two\"\"\",10\nB,,2\nC\n");
        eq(4, data.rows);
        eq(3, data.columns);
        eq("one,\n\"two\"", data.value(1, 1));
        eq("C,,x", patched("C", data.edit(3, 2, "x")));
        eq("[2, 1, 3]", Arrays.toString(new Query(1, -1, "", 2, false).project(data)));
        eq("[1]", Arrays.toString(new Query(1, -1, "\"TWO\"", -1, false).project(data)));
        eq("note,name,age\n\"one,\n\"\"two\"\"\",A,10\n,B,2\n,C\n", data.moveColumn(0, 1));
        eq("name,note,age\nC\nA,\"one,\n\"\"two\"\"\",10\nB,,2\n", data.reorder(new int[]{3, 1, 2}, 1));
        eq(1, Csv.parse("").rows);
        eq(2, Csv.parse("\n\n").rows);
        eq("a\nb\n\"\"", patched("a\n\nb", Csv.parse("a\n\nb").moveRow(1, 2)));
        for (String bad : new String[]{"a,\"bad", "\"a\"x,b"}) {
            try {
                Csv.parse(bad);
                throw new AssertionError("accepted " + bad);
            } catch (IllegalArgumentException expected) {}
        }
        randomized();
        swing();
        System.out.println("CSV parser, 2,000 randomized edits, view mapping and Swing synchronization passed");
    }

    private static String patched(String text, Csv.Patch p) {
        return text.substring(0, p.start()) + p.text() + text.substring(p.end());
    }

    private static void randomized() {
        Random random = new Random(42);
        String[] values = {"", "a", "a,b", "\n", "你好\n\"\"", "x🙂", "尾行\n", "\"", "a\nb\nc"};
        StringBuilder source = new StringBuilder();
        for (int i = 0; i < 1800; i++) source.append(i).append(",\"\",z,\n");
        Csv data = Csv.parse(source.toString());
        for (int i = 0; i < 2000; i++) {
            int r = random.nextInt(data.rows), col = random.nextInt(4);
            String value = values[random.nextInt(values.length)];
            Csv.Patch p = data.edit(r, col, value);
            int start = data.offset(r);
            source.replace(start + p.start(), start + p.end(), p.text());
            data = data.replaceRow(r, patched(data.row(r), p));
            eq(value, data.value(r, col));
        }
        Csv check = Csv.parse(source.toString());
        eq(data.rows, check.rows);
        for (int i = 0; i < data.rows; i++) {
            eq(check.offset(i), data.offset(i));
            eq(check.row(i), data.row(i));
        }
    }

    private static final class Memory implements CsvGrid.Source {
        String text = "name,n\nA,10\nB,2\nC,1";
        long version;
        @Override public long stamp() { return version; }
        @Override public CharSequence snapshot() { return text; }
        @Override public boolean replace(long stamp, Csv.Patch patch) {
            if (version != stamp) return false;
            text = patched(text, patch);
            version++;
            return true;
        }
    }

    private static CsvGrid grid;
    private static void await(BooleanSupplier condition) throws Exception {
        var ready = new AtomicBoolean();
        for (int i = 0; i < 500; i++) {
            SwingUtilities.invokeAndWait(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            Thread.sleep(10);
        }
        throw new AssertionError("Timeout: " + grid.status.getText());
    }

    private static void swing() throws Exception {
        Memory file = new Memory();
        SwingUtilities.invokeAndWait(() -> {
            grid = new CsvGrid(file);
            grid.reload(0);
        });
        try {
            await(() -> grid.table.getRowCount() == 3 && grid.table.isEnabled());
            var t = grid.table;
            SwingUtilities.invokeAndWait(() -> {
                t.changeSelection(1, 0, false, false);
                grid.up.doClick(0);
                eq("name,n\nB,2\nA,10\nC,1", file.text);
                grid.right.doClick(0);
            });
            await(() -> t.isEnabled() && file.text.equals("n,name\n2,B\n10,A\n1,C"));
            SwingUtilities.invokeAndWait(() -> {
                grid.scope.setSelectedIndex(2);
                grid.search.setText("A");
                grid.search.setText("c");
            });
            await(() -> t.getRowCount() == 1 && "C".equals(t.getValueAt(0, 1)));
            SwingUtilities.invokeAndWait(() -> {
                eq(false, grid.up.isEnabled());
                eq(true, t.editCellAt(0, 1));
                JTextArea a = (JTextArea) ((JScrollPane)t.getEditorComponent()).getViewport().getView();
                a.setText("new,\n\"note\"");
                t.commit();
                eq("n,name\n2,B\n10,A\n1,\"new,\n\"\"note\"\"\"", file.text);
            });
            await(() -> t.getRowCount() == 0);
            SwingUtilities.invokeAndWait(() -> {
                grid.search.setText("");
                var h = t.getTableHeader();
                h.dispatchEvent(new MouseEvent(h, MouseEvent.MOUSE_CLICKED, 1, 0, 10, 8, 1, false, MouseEvent.BUTTON1));
            });
            await(() -> grid.apply.isEnabled());
            SwingUtilities.invokeAndWait(() -> {
                eq("1", t.getValueAt(0, 0));
                eq(true, file.text.startsWith("n,name\n2,B"));
                grid.apply.doClick(0);
            });
            await(() -> t.isEnabled() && file.text.endsWith("\n2,B\n10,A"));
            SwingUtilities.invokeAndWait(() -> {
                file.text = "x,y\nother,change";
                file.version++;
                t.setValueAt("stale", 0, 1);
                eq("x,y\nother,change", file.text);
            });
            await(() -> t.isEnabled() && "other".equals(t.getValueAt(0, 0)));
            SwingUtilities.invokeAndWait(() -> {
                file.text = "a,\"broken";
                file.version++;
                grid.reload(0);
            });
            await(() -> !t.isEnabled() && grid.status.getText().contains("未闭合"));
            SwingUtilities.invokeAndWait(() -> {
                file.text = "a,b\n1,2\n3,4";
                file.version++;
                grid.reload(0);
            });
            await(() -> t.isEnabled() && t.getRowCount() == 2);
            SwingUtilities.invokeAndWait(() -> {
                grid.header.doClick(0);
                eq(3, t.getRowCount());
                eq("a", t.getValueAt(0, 0));
                t.editCellAt(0, 0);
                t.getCellEditor().cancelCellEditing();
                eq("a,b\n1,2\n3,4", file.text);
            });
        } finally {
            SwingUtilities.invokeAndWait(grid::close);
        }
    }
}
