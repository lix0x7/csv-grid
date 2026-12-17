package local.csvgrid;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

// Radix Slate 与 Blue。颜色随 IDEA 的明暗主题切换。
enum GridStyle {
    BASE(0xFCFCFD, 0x111113), PANEL(0xF9F9FB, 0x18191B), HOVER(0xF0F0F3, 0x212225),
    LINE(0xD9D9E0, 0x363A3F), EDGE(0xCDCED6, 0x43484E), FAINT(0x8B8D98, 0x696E77),
    MUTED(0x60646C, 0xB0B4BA), TEXT(0x1C2024, 0xEDEEF0), WASH(0xF4FAFF, 0x0D1520),
    SELECT(0xE6F4FE, 0x0D2847), PRESSED(0xD5EFFF, 0x003362), BLUE(0x0090FF, 0x0090FF),
    ACCENT(0x0D74CE, 0x70B8FF);

    private final Color light, dark;
    GridStyle(int light, int dark) {
        this.light = new Color(light);
        this.dark = new Color(dark);
    }

    Color color() {
        return UIManager.getColor("Panel.background").getRed() < 128 ? dark : light;
    }

    static Font font(int size) {
        Font base = UIManager.getFont("Label.font");
        return base.deriveFont(Font.PLAIN, Math.max(1f, base.getSize2D() / 13f) * size);
    }

    static Graphics2D paintOn(Graphics g) {
        var p = (Graphics2D) g.create();
        p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        p.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        p.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return p;
    }

    static void line(Graphics2D g, GridStyle color, int x, int y, int x2, int y2) {
        g.setStroke(new BasicStroke(.5f));
        g.setColor(color.color());
        g.draw(new Line2D.Float(x + .25f, y + .25f, x2 + .25f, y2 + .25f));
    }

    static int baseline(FontMetrics fm, int height) {
        return (height - fm.getHeight()) / 2 + fm.getAscent();
    }

    enum Glyph implements Icon {
        SEARCH, HEAD, WRAP, UP, DOWN, LEFT, RIGHT, SORT, CHEVRON, APPLY, GRID, CLOSE;

        @Override public int getIconWidth() { return 16; }
        @Override public int getIconHeight() { return 16; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            var p = paintOn(g);
            p.translate(x, y);
            if (c != null) p.setColor(c.getForeground());
            p.setStroke(new BasicStroke(1.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case SEARCH -> {
                    p.drawOval(2, 2, 10, 10);
                    p.drawLine(10, 10, 14, 14);
                }
                case GRID, HEAD -> {
                    p.draw(new RoundRectangle2D.Float(1.5f, 2, 13, 12, 2.5f, 2.5f));
                    p.drawLine(2, 6, 14, 6);
                    p.drawLine(6, 6, 6, 14);
                    if (this == GRID) p.drawLine(2, 10, 14, 10);
                    else p.fillRoundRect(2, 2, 12, 4, 2, 2);
                }
                case WRAP -> {
                    p.drawLine(1, 3, 14, 3);
                    p.drawLine(1, 12, 5, 12);
                    p.drawLine(1, 7, 12, 7);
                    p.drawArc(9, 7, 5, 5, 90, -180);
                    p.drawLine(12, 12, 8, 12);
                    path(p, 10, 10, 8, 12, 10, 14);
                }
                case UP, DOWN, LEFT, RIGHT -> {
                    double angle = this == DOWN ? Math.PI : this == LEFT ? -Math.PI / 2 : this == RIGHT ? Math.PI / 2 : 0;
                    p.rotate(angle, 8, 8);
                    p.drawLine(8, 2, 8, 14);
                    path(p, 3, 7, 8, 2, 13, 7);
                }
                case SORT -> {
                    path(p, 5, 6, 8, 3, 11, 6);
                    path(p, 5, 10, 8, 13, 11, 10);
                }
                case CHEVRON -> path(p, 4, 6, 8, 10, 12, 6);
                case APPLY -> {
                    p.drawLine(1, 3, 11, 3);
                    p.drawLine(1, 7, 7, 7);
                    p.drawLine(1, 11, 4, 11);
                    path(p, 7, 11, 10, 14, 15, 8);
                }
                case CLOSE -> {
                    p.drawLine(4, 4, 12, 12);
                    p.drawLine(12, 4, 4, 12);
                }
            }
            p.dispose();
        }

        private static void path(Graphics2D g, int x1, int y1, int x2, int y2, int x3, int y3) {
            Path2D path = new Path2D.Float();
            path.moveTo(x1, y1);
            path.lineTo(x2, y2);
            path.lineTo(x3, y3);
            g.draw(path);
        }
    }
}
