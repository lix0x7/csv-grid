package local.csvgrid;

import javax.swing.*;
import javax.swing.table.TableCellEditor;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.util.EventObject;
import java.awt.event.MouseEvent;
import java.util.function.IntUnaryOperator;

import static local.csvgrid.GridStyle.*;

final class GridTable extends JTable {
    private final CellEditor editor = new CellEditor();
    private final Rail rail = new Rail();
    private IntUnaryOperator rowNumber;
    private int sort = -1;
    private boolean descending;
    private int hovered = -1;

    GridTable() {
        setAutoResizeMode(AUTO_RESIZE_OFF);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setCellSelectionEnabled(true);
        setShowGrid(false);
        setIntercellSpacing(new Dimension(0, 0));
        setFillsViewportHeight(true);
        putClientProperty("terminateEditOnFocusLost", true);
        getTableHeader().setReorderingAllowed(false);
        getTableHeader().setDefaultRenderer(new Cell(true));
        getTableHeader().setOpaque(false);
        getTableHeader().setBorder(BorderFactory.createEmptyBorder());
        setDefaultEditor(Object.class, editor);
        setDefaultRenderer(Object.class, new Cell(false));
        bind(this, KeyEvent.VK_ENTER, 0, "edit", () -> {
            if (getSelectedRow() >= 0 && getSelectedColumn() >= 0 && editCellAt(getSelectedRow(), getSelectedColumn()))
                editor.area.requestFocusInWindow();
        });
        var listener = new java.awt.event.MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) { hover(rowAtPoint(e.getPoint())); }
            @Override public void mouseExited(MouseEvent e) { hover(-1); }
        };
        addMouseMotionListener(listener);
        addMouseListener(listener);
        getSelectionModel().addListSelectionListener(e -> {
            rail.repaint();
            repaint();
        });
        getColumnModel().getSelectionModel().addListSelectionListener(e -> getTableHeader().repaint());
    }

    @Override public void updateUI() {
        super.updateUI();
        setFont(GridStyle.font(13));
        setBackground(BASE.color());
        setForeground(TEXT.color());
        if (getTableHeader() != null) getTableHeader().setFont(GridStyle.font(13));
    }

    JScrollPane scrollPane(IntUnaryOperator number) {
        rowNumber = number;
        var pane = new JScrollPane(this);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setBackground(PANEL.color());
        for (var bar : new JScrollBar[]{pane.getHorizontalScrollBar(), pane.getVerticalScrollBar()}) {
            bar.setPreferredSize(new Dimension(10, 10));
            bar.setBorder(null);
            bar.setUI(new BasicScrollBarUI() {
                private JButton spacer() {
                    JButton button = new JButton();
                    button.setPreferredSize(new Dimension(0, 0));
                    return button;
                }
                @Override protected JButton createDecreaseButton(int direction) { return spacer(); }
                @Override protected JButton createIncreaseButton(int direction) { return spacer(); }
                @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
                    g.setColor(PANEL.color());
                    g.fillRect(r.x, r.y, r.width, r.height);
                }
                @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                    var p = paintOn(g);
                    p.setColor((isThumbRollover() || isDragging ? FAINT : EDGE).color());
                    p.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
                    p.dispose();
                }
            });
        }
        pane.setViewportBorder(null);
        pane.setRowHeaderView(rail);
        pane.setCorner(JScrollPane.UPPER_LEFT_CORNER, new Rail());
        pane.getViewport().setBackground(BASE.color());
        pane.getRowHeader().setBackground(PANEL.color());
        pane.setColumnHeaderView(getTableHeader());
        pane.getColumnHeader().setBackground(PANEL.color());
        return pane;
    }

    @Override public boolean getScrollableTracksViewportWidth() {
        return getParent() instanceof JViewport port && port.getWidth() > getPreferredSize().width;
    }

    void setSort(int column, boolean descending) {
        this.sort = column;
        this.descending = descending;
        getTableHeader().repaint();
        rail.revalidate();
        rail.repaint();
    }

    private void hover(int row) {
        if (hovered == row) return;
        if (hovered >= 0) repaint(0, hovered * getRowHeight(), getWidth(), getRowHeight());
        hovered = row;
        if (hovered >= 0) repaint(0, hovered * getRowHeight(), getWidth(), getRowHeight());
    }

    void showLines(boolean expanded) {
        setRowHeight(getFontMetrics(getFont()).getHeight() * (expanded ? 3 : 1) + 16);
        rail.revalidate();
        rail.repaint();
    }

    void commit() {
        if (isEditing()) getCellEditor().stopCellEditing();
    }

    private static void bind(JComponent c, int key, int modifiers, String name, Runnable action) {
        c.getInputMap().put(KeyStroke.getKeyStroke(key, modifiers), name);
        c.getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                action.run();
            }
        });
    }

    static String letter(int col) {
        StringBuilder name = new StringBuilder();
        for (int i = col + 1; i > 0; i = (i - 1) / 26) name.append((char) ('A' + (i - 1) % 26));
        return name.reverse().toString();
    }

    // 行号沿用源记录序号，排序和筛选后仍能定位原始记录。
    private final class Rail extends JComponent {
        @Override public Dimension getPreferredSize() {
            return new Dimension(62, getRowCount() * getRowHeight());
        }

        @Override protected void paintComponent(Graphics g) {
            var p = paintOn(g);
            int w = getWidth(), h = getHeight();
            p.setColor(PANEL.color());
            p.fillRect(0, 0, w, h);
            if (this != rail) {
                p.setColor(MUTED.color());
                Glyph.GRID.paintIcon(null, p, (w - 16) / 2, (h - 16) / 2);
                line(p, EDGE, 0, h - 1, w, h - 1);
            } else {
                Rectangle clip = g.getClipBounds();
                int step = getRowHeight();
                p.setFont(GridStyle.font(12));
                var fm = p.getFontMetrics();
                int stop = Math.min(getRowCount(), (clip.y + clip.height) / step + 1);
                for (int r = clip.y / step; r < stop; r++) {
                    int y = r * step;
                    boolean active = r == getSelectedRow();
                    if (active) {
                        p.setColor(SELECT.color());
                        p.fillRect(0, y, w, step);
                    }
                    p.setColor((active ? ACCENT : MUTED).color());
                    String number = String.valueOf(rowNumber.applyAsInt(r));
                    p.drawString(number, (w - fm.stringWidth(number)) / 2, y + baseline(fm, step));
                    line(p, LINE, 0, y + step - 1, w, y + step - 1);
                }
            }
            line(p, EDGE, w - 1, 0, w - 1, h);
            p.dispose();
        }
    }

    // 表头和单元格共用轻量绘制器，不为滚动经过的每个值构造 Swing 文本文档。
    private final class Cell extends JComponent implements TableCellRenderer {
        private final boolean heading;
        private String value;
        private int row, col;
        private boolean selected;

        Cell(boolean heading) {
            this.heading = heading;
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(130, getFontMetrics(GridTable.this.getFont()).getHeight() + 20);
        }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focus, int row, int col) {
            this.value = value == null ? "" : value.toString();
            this.row = row;
            this.col = col;
            this.selected = !heading && table.isCellSelected(row, col);
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            var p = paintOn(g);
            int w = getWidth(), h = getHeight();
            boolean active = heading && (col == getSelectedColumn() || col == sort);
            var bg = heading ? (active ? SELECT : PANEL) : selected ? SELECT :
                    row == getSelectedRow() ? WASH : row == hovered ? PANEL : BASE;
            p.setColor(bg.color());
            p.fillRect(0, 0, w, h);
            line(p, heading ? EDGE : LINE, 0, h - 1, w, h - 1);
            line(p, LINE, w - 1, 0, w - 1, h);
            if (selected) {
                p.setColor(BLUE.color());
                p.setStroke(new BasicStroke(.5f));
                p.draw(new java.awt.geom.Rectangle2D.Float(.25f, .25f, w - .5f, h - .5f));
            }
            p.setFont(GridTable.this.getFont());
            var fm = p.getFontMetrics();
            int x = 14, right = 12;
            if (heading) {
                p.setColor((active ? ACCENT : MUTED).color());
                p.setFont(GridStyle.font(12));
                String column = letter(col);
                p.drawString(column, x, baseline(p.getFontMetrics(), h));
                x += p.getFontMetrics().stringWidth(column) + 10;
                p.setColor((col == sort ? ACCENT : FAINT).color());
                Glyph icon = col != sort ? Glyph.SORT : descending ? Glyph.DOWN : Glyph.UP;
                icon.paintIcon(null, p, w - 26, (h - 16) / 2);
                right = 32;
                p.setFont(GridTable.this.getFont().deriveFont(Font.BOLD));
                fm = p.getFontMetrics();
            }
            p.setColor((active ? ACCENT : TEXT).color());
            int width = w - x - right;
            p.clipRect(x, 0, Math.max(0, width), h);
            int limit = heading ? 1 : Math.max(1, (h - 12) / fm.getHeight());
            int count = 1;
            for (int i = 0; count < limit && (i = value.indexOf('\n', i)) >= 0; i++) count++;
            int y = baseline(fm, h - (count - 1) * fm.getHeight());
            int start = 0;
            for (int i = 0; i < count; i++) {
                int end = value.indexOf('\n', start);
                if (end < 0) end = value.length();
                String text = value.substring(start, Math.min(end, start + 512));
                if (i == count - 1 && end < value.length() || end - start > 512) text += "…";
                p.drawString(BasicGraphicsUtils.getClippedString(this, fm, text, Math.max(0, width)), x, y);
                y += fm.getHeight();
                start = end + 1;
            }
            p.dispose();
        }
    }
    private static final class CellEditor extends AbstractCellEditor implements TableCellEditor {
        private final JTextArea area = new JTextArea();
        private final JScrollPane scroll = new JScrollPane(area);

        CellEditor() {
            scroll.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 8));
            scroll.setViewportBorder(null);
            area.setMargin(new Insets(5, 4, 5, 2));
            area.setBackground(SELECT.color());
            area.setForeground(TEXT.color());
            area.setSelectionColor(PRESSED.color());
            area.setSelectedTextColor(TEXT.color());
            area.setCaretColor(ACCENT.color());
            area.setLineWrap(true);
            area.setFocusTraversalKeysEnabled(true);
            bind(area, KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK, "newline", () -> area.replaceSelection("\n"));
            bind(area, KeyEvent.VK_ENTER, 0, "commit", this::stopCellEditing);
            bind(area, KeyEvent.VK_ESCAPE, 0, "cancel", this::cancelCellEditing);
        }

        @Override public Object getCellEditorValue() { return area.getText(); }

        @Override public boolean isCellEditable(EventObject e) {
            return !(e instanceof MouseEvent mouse) || mouse.getClickCount() >= 2;
        }

        @Override public Component getTableCellEditorComponent(JTable table, Object value, boolean selected, int r, int c) {
            area.setFont(table.getFont());
            area.setText((String) value);
            area.selectAll();
            SwingUtilities.invokeLater(() -> {
                if (table.isEditing() && table.getCellEditor() == this) area.requestFocusInWindow();
            });
            return scroll;
        }
    }
}
