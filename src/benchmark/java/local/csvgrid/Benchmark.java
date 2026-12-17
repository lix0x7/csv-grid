package local.csvgrid;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class Benchmark {
    private static CsvGrid grid;
    private static long start;
    private static double elapsed() { return (System.nanoTime() - start) / 1_000_000.0; }

    public static void main(String[] args) throws Exception {
        StringBuilder input = new StringBuilder("id,name,amount,city,notes,code\n");
        var random = new Random(1);
        for (int i = 0; i < 200_000; i++) {
            input.append(i).append(",user-").append(i).append(',').append(random.nextInt(1_000_000))
                    .append(",上海,").append(i % 500 == 0 ? "\"line one,\nline two\"" : "normal").append(",cn\n");
        }
        String text = input.toString();
        for (int pass = 0; pass < 3; pass++) {
            start = System.nanoTime();
            Csv data = Csv.parse(text);
            double parse = elapsed();
            start = System.nanoTime();
            int[] filtered = new Query(1, -1, "two", -1, false).project(data);
            double filter = elapsed();
            start = System.nanoTime();
            int[] sorted = new Query(1, -1, "", 2, false).project(data);
            double sort = elapsed();
            if (filtered.length != 400 || sorted.length != 200000) throw new AssertionError();
            System.out.printf("200k rows x 6, pass %d: parse %.1f ms, filter %.1f ms, numeric sort %.1f ms%n",
                    pass + 1, parse, filter, sort);
        }

        var ready = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            grid = new CsvGrid(new CsvGrid.Source() {
                final StringBuilder buffer = new StringBuilder(text);
                long revision;
                @Override public long stamp() { return revision; }
                @Override public CharSequence snapshot() { return text; }
                @Override public boolean replace(long stamp, Csv.Patch p) {
                    buffer.replace(p.start(), p.end(), p.text());
                    revision++;
                    return true;
                }
            });
            grid.status.addPropertyChangeListener("text", e -> {
                if (grid.table.isEnabled() && grid.table.getRowCount() == 200000) ready.countDown();
            });
            grid.reload(0);
        });
        if (!ready.await(10, TimeUnit.SECONDS)) throw new AssertionError("Table load timed out");
        SwingUtilities.invokeAndWait(() -> {
            var table = grid.table;
            table.showLines(false);
            table.setSize(table.getPreferredSize());
            var image = new BufferedImage(1080, 720, BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            double[] frames = new double[200], edits = new double[200];
            for (int i = -50; i < frames.length; i++) {
                int row = random.nextInt(199900);
                int y = table.getRowHeight() * row;
                graphics.translate(0, -y);
                graphics.setClip(0, y, 1080, 720);
                start = System.nanoTime();
                table.paint(graphics);
                if (i >= 0) frames[i] = elapsed();
                graphics.translate(0, y);
                start = System.nanoTime();
                table.setValueAt("edited", row, 4);
                if (i >= 0) edits[i] = elapsed();
            }
            Arrays.sort(frames);
            Arrays.sort(edits);
            System.out.printf("Swing headless 1080x720 paint p50 %.3f ms p95 %.3f ms, memory edit p50 %.3f ms p95 %.3f ms%n",
                    frames[99], frames[189], edits[99], edits[189]);
            graphics.dispose();
            grid.close();
        });
    }
}
