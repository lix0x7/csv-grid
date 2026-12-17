package local.csvgrid;

import javax.swing.*;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicTextFieldUI;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;

import static local.csvgrid.GridStyle.*;
import static local.csvgrid.GridStyle.Glyph.*;

final class GridToolbar extends JPanel {
    final JTextField search = new JTextField() {
        @Override public void updateUI() {
            setUI(new BasicTextFieldUI());
            setFont(GridStyle.font(13));
            setOpaque(false);
            setBorder(null);
            setForeground(TEXT.color());
            setCaretColor(ACCENT.color());
            setSelectionColor(PRESSED.color());
            setSelectedTextColor(TEXT.color());
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!getText().isEmpty() || hasFocus()) return;
            var p = paintOn(g);
            p.setColor(MUTED.color());
            p.drawString("筛选内容", 0, baseline(p.getFontMetrics(), getHeight()));
            p.dispose();
        }
    };
    final JComboBox<String> scope = new JComboBox<>() {
        @Override public void updateUI() {
            setUI(new BasicComboBoxUI() {
                @Override protected JButton createArrowButton() {
                    var button = new Tool(CHEVRON, "", "选择筛选列");
                    button.setFocusable(false);
                    return button;
                }

                @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean focus) {}
                @Override public void paintCurrentValue(Graphics g, Rectangle b, boolean focus) {
                    if (getSelectedItem() == null) return;
                    var p = paintOn(g);
                    p.setColor(focus ? ACCENT.color() : MUTED.color());
                    p.setFont(getFont());
                    p.clipRect(6, 0, b.width - 6, getHeight());
                    p.drawString(getSelectedItem().toString(), 9, baseline(p.getFontMetrics(), getHeight()));
                    p.dispose();
                }
            });
            setOpaque(false);
            setFont(GridStyle.font(12));
            setBorder(null);
        }
    };
    final JButton up = new Tool(UP, "", "上移行");
    final JButton down = new Tool(DOWN, "", "下移行");
    final JButton left = new Tool(LEFT, "", "左移列");
    final JButton right = new Tool(RIGHT, "", "右移列");
    final JButton apply = new Tool(APPLY, "写入排序", "将排序写回文件");
    final JButton header = new Tool(HEAD, "表头", "首行作表头");
    final JButton lines = new Tool(WRAP, "多行", "展开多行文本");
    private final JButton clear = new Tool(CLOSE, "", "清空筛选");
    private final JPanel filter = new JPanel(null) {
        @Override protected void paintComponent(Graphics g) {
            var p = paintOn(g);
            boolean active = search.hasFocus() || scope.hasFocus();
            var box = new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 12, 12);
            p.setColor((active ? BASE : PANEL).color());
            p.fill(box);
            p.setColor((active ? BLUE : EDGE).color());
            p.setStroke(new BasicStroke(.5f));
            p.draw(box);
            p.setColor((active ? ACCENT : MUTED).color());
            SEARCH.paintIcon(null, p, 11, (getHeight() - 16) / 2);
            line(p, EDGE, scope.getX(), 8, scope.getX(), getHeight() - 8);
            p.dispose();
        }
        @Override public void doLayout() {
            int w = getWidth(), h = getHeight(), tail = Math.min(106, w / 3);
            scope.setBounds(w - tail, 2, tail - 3, h - 4);
            clear.setBounds(w - tail - 29, 3, 26, h - 6);
            search.setBounds(35, 1, Math.max(0, w - tail - (clear.isVisible() ? 64 : 40)), h - 2);
        }
    };

    GridToolbar() {
        super(null);
        header.setModel(new JToggleButton.ToggleButtonModel());
        lines.setModel(new JToggleButton.ToggleButtonModel());
        apply.setVisible(false);
        clear.setVisible(false);
        clear.addActionListener(e -> {
            search.setText("");
            search.requestFocusInWindow();
        });
        search.getAccessibleContext().setAccessibleName("筛选内容");
        scope.getAccessibleContext().setAccessibleName("筛选列");
        search.registerKeyboardAction(e -> search.setText(""), KeyStroke.getKeyStroke("ESCAPE"), WHEN_FOCUSED);
        var focus = new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { filter.repaint(); }
            @Override public void focusLost(FocusEvent e) { filter.repaint(); }
        };
        search.addFocusListener(focus);
        scope.addFocusListener(focus);
        filter.add(search);
        filter.add(clear);
        filter.add(scope);
        add(filter);
        for (var b : new JButton[]{up, down, left, right, header, lines, apply}) add(b);
    }

    void enableTools(boolean enabled) {
        for (Component c : getComponents()) c.setEnabled(enabled);
        for (Component c : filter.getComponents()) c.setEnabled(enabled);
    }

    void showClear() {
        clear.setVisible(!search.getText().isEmpty());
        filter.revalidate();
        filter.repaint();
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(0, Math.max(54, search.getPreferredSize().height + 34));
    }

    // 宽度不足时收起文字标签，优先为筛选框留空间。
    @Override public void doLayout() {
        int x = getWidth() - 14, y = (getHeight() - 30) / 2;
        boolean compact = x < 665;
        if (apply.isVisible()) {
            int width = compact ? 30 : 100;
            apply.setBounds(x -= width, y, width, 30);
            x -= 8;
        }
        for (var b : new JButton[]{lines, header}) {
            int width = compact ? 30 : 70;
            b.setBounds(x -= width, y, width, 30);
            x -= 4;
        }
        x -= 18;
        for (var b : new JButton[]{right, left, down, up}) {
            b.setBounds(x -= 30, y, 30, 30);
            x -= 2;
        }
        filter.setBounds(16, y - 1, Math.max(0, Math.min(360, x - 30)), 32);
    }

    @Override protected void paintComponent(Graphics g) {
        var p = paintOn(g);
        p.setColor(BASE.color());
        p.fillRect(0, 0, getWidth(), getHeight());
        int x = header.getX() - 12;
        line(p, EDGE, x, 18, x, getHeight() - 18);
        line(p, LINE, 0, getHeight() - 1, getWidth(), getHeight() - 1);
        p.dispose();
    }

    private static final class Tool extends JButton {
        Tool(Glyph icon, String text, String tooltip) {
            super(text, icon);
            setRolloverEnabled(true);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(tooltip);
            getAccessibleContext().setAccessibleName(tooltip);
        }

        @Override protected void paintComponent(Graphics g) {
            var p = paintOn(g);
            int w = getWidth(), h = getHeight();
            var m = getModel();
            boolean active = isSelected() || getIcon() == APPLY && isEnabled();
            if (active || m.isRollover() || hasFocus()) {
                p.setColor((active ? (m.isRollover() ? PRESSED : SELECT) : HOVER).color());
                p.fillRoundRect(0, 0, w, h, 10, 10);
            }
            if (hasFocus()) {
                p.setStroke(new BasicStroke(.5f));
                p.setColor(BLUE.color());
                p.drawRoundRect(1, 1, w - 2, h - 2, 10, 10);
            }
            p.setColor((!isEnabled() ? FAINT : active ? ACCENT : m.isRollover() ? TEXT : MUTED).color());
            p.setFont(GridStyle.font(13));
            String label = w > 42 ? getText() : "";
            int x = (w - 16 - (label.isEmpty() ? 0 : 6 + p.getFontMetrics().stringWidth(label))) / 2;
            getIcon().paintIcon(null, p, x, (h - 16) / 2);
            p.drawString(label, x + 22, baseline(p.getFontMetrics(), h));
            p.dispose();
        }
    }
}
