package local.csvgrid;

import javax.swing.*;
import static local.csvgrid.GridStyle.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class CsvGrid extends JPanel {
    interface Source {
        default void dispatch(Runnable action) { SwingUtilities.invokeLater(action); }
        long stamp();
        CharSequence snapshot();
        boolean replace(long stamp, Csv.Patch patch);
    }

    private final Source source;
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("CSV Grid").factory());
    private Future<?> pending;
    private long ticket, version;
    private boolean closed, updating, locked, initialized;
    private Csv csv;
    private int first;
    private int[] order;
    private int sort = -1;
    private boolean descending;
    private final Model model = new Model();
    final GridTable table = new GridTable();
    private final GridToolbar controls = new GridToolbar();
    final JTextField search = controls.search;
    final JComboBox<String> scope = controls.scope;
    final JButton header = controls.header, lines = controls.lines;
    final JButton up = controls.up, down = controls.down, left = controls.left, right = controls.right;
    final JButton apply = controls.apply;
    final JLabel status = new JLabel();
    private final JLabel location = new JLabel();

    CsvGrid(Source source) {
        super(new BorderLayout());
        this.source = source;
        worker.setRemoveOnCancelPolicy(true);
        worker.setKeepAliveTime(30, TimeUnit.SECONDS);
        worker.allowCoreThreadTimeOut(true);
        table.setModel(model);
        table.showLines(false);
        table.getSelectionModel().addListSelectionListener(e -> buttons());
        table.getColumnModel().getSelectionModel().addListSelectionListener(e -> buttons());
        table.getTableHeader().setToolTipText("点击列名切换升序、降序和原序");
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int col = table.columnAtPoint(e.getPoint());
                if (locked || col < 0 || !SwingUtilities.isLeftMouseButton(e) || e.getClickCount() != 1) return;
                table.commit();
                if (sort != col) {
                    sort = col;
                    descending = false;
                } else if (!descending) descending = true;
                else sort = -1;
                refresh(0);
            }
        });

        search.setToolTipText("忽略大小写，清空恢复全部行");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { controls.showClear(); refresh(100); }
            @Override public void removeUpdate(DocumentEvent e) { controls.showClear(); refresh(100); }
            @Override public void changedUpdate(DocumentEvent e) {}
        });
        up.setToolTipText("上移当前行，须先清空筛选并恢复原序");
        down.setToolTipText("下移当前行，须先清空筛选并恢复原序");
        apply.setToolTipText("将当前排序写回文件，须先清空筛选");
        scope.addActionListener(e -> refresh(0));
        header.addActionListener(e -> {
            table.commit();
            columnNames();
            refresh(0);
        });
        lines.addActionListener(e -> table.showLines(lines.isSelected()));
        up.addActionListener(e -> moveRow(-1));
        down.addActionListener(e -> moveRow(1));
        left.addActionListener(e -> moveColumn(-1));
        right.addActionListener(e -> moveColumn(1));
        apply.addActionListener(e -> {
            table.commit();
            if (!apply.isEnabled()) return;
            Csv data = csv;
            int[] sorted = order;
            int start = first;
            rewrite(() -> data.reorder(sorted, start), -1, -1);
        });

        add(controls, BorderLayout.NORTH);
        add(table.scrollPane(row -> sourceRow(row) - first + 1), BorderLayout.CENTER);
        var footer = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                var p = paintOn(g);
                p.setColor(PANEL.color());
                p.fillRect(0, 0, getWidth(), getHeight());
                line(p, LINE, 0, 0, getWidth(), 0);
                p.dispose();
            }
        };
        footer.setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
        for (var label : new JLabel[]{status, location}) {
            label.setFont(GridStyle.font(12));
            label.setForeground(MUTED.color());
        }
        footer.add(status);
        footer.add(location, BorderLayout.EAST);
        table.addPropertyChangeListener("tableCellEditor", e -> buttons());
        add(footer, BorderLayout.SOUTH);
        lock("正在读取…");
    }

    // 解析、排序、筛选和整列移动都基于不可变快照。只接收最后一次请求的结果。
    private <T> void run(int delay, Supplier<T> task, Consumer<T> done) {
        long id = ++ticket;
        if (pending != null) pending.cancel(true);
        pending = worker.schedule(() -> {
            try {
                T result = task.get();
                source.dispatch(() -> {
                    if (id == ticket && !closed) done.accept(result);
                });
            } catch (CancellationException ignored) {
            } catch (RuntimeException ex) {
                source.dispatch(() -> {
                    if (id == ticket && !closed) lock(ex.getMessage());
                });
            }
        }, delay, TimeUnit.MILLISECONDS);
    }

    void activate() {
        if (!initialized || source.stamp() != version) reload(0);
    }

    void reload(int delay) {
        if (closed) return;
        if (table.isEditing()) table.getCellEditor().cancelCellEditing();
        lock("正在读取…");
        long stamp = source.stamp();
        CharSequence snapshot = source.snapshot();
        run(delay, () -> Csv.parse(snapshot.toString()), data -> {
            if (source.stamp() != stamp) return;
            version = stamp;
            install(data, -1, -1);
        });
    }

    private void install(Csv data, int row, int col) {
        boolean structure = csv == null || csv.columns != data.columns;
        csv = data;
        if (!initialized) {
            header.setSelected(data.rows > 1);
            lines.setSelected(data.multiline);
            initialized = true;
        }
        if (sort >= data.columns) sort = -1;
        if (header.isSelected() && data.rows == 1) header.setSelected(false);
        first = header.isSelected() ? 1 : 0;
        order = null;
        model.clear();
        if (structure) {
            model.fireTableStructureChanged();
            // 按前 24 条记录估算初始列宽，后续刷新保留用户调整。
            var fm = table.getFontMetrics(table.getFont());
            int sample = data.columns <= 128 ? Math.min(24, model.getRowCount()) : 0;
            String[] titles = first == 1 ? data.fields(0, true) : new String[0];
            for (int i = 0; i < data.columns; i++) {
                int width = 120;
                if (i < titles.length && titles[i].length() < 64)
                    width = Math.max(width, fm.stringWidth(titles[i]) + 78);
                for (int r = 0; r < sample; r++) {
                    String value = model.getValueAt(r, i);
                    width = Math.max(width, value.length() > 64 ? 320 : fm.stringWidth(value) + 40);
                }
                var column = table.getColumnModel().getColumn(i);
                column.setMinWidth(76);
                column.setPreferredWidth(Math.min(width, 320));
            }
        } else model.fireTableDataChanged();
        columnNames();
        table.showLines(lines.isSelected());
        locked = false;
        table.setEnabled(true);
        controls.enableTools(true);
        refresh(0);
        if (row >= first && row < csv.rows && col >= 0 && col < csv.columns)
            table.changeSelection(row - first, col, false, false);
    }

    private void columnNames() {
        updating = true;
        int selected = scope.getSelectedIndex();
        String[] names = header.isSelected() ? csv.fields(0, true) : new String[0];
        String[] items = new String[csv.columns + 1];
        items[0] = "全部列";
        for (int i = 0; i < csv.columns; i++) {
            String title = i < names.length ? names[i].replace('\n', ' ') : "";
            if (title.isBlank()) title = "列 " + (i + 1);
            if (title.length() > 100) title = title.substring(0, 100) + "…";
            if (title.regionMatches(true, 0, "<html>", 0, 6)) title = " " + title;
            table.getColumnModel().getColumn(i).setHeaderValue(title);
            items[i + 1] = GridTable.letter(i) + "   " + title;
        }
        scope.setModel(new DefaultComboBoxModel<>(items));
        scope.setSelectedIndex(Math.max(0, Math.min(selected, csv.columns)));
        updating = false;
    }

    private void refresh(int delay) {
        if (updating || locked || closed) return;
        var query = new Query(header.isSelected() ? 1 : 0, scope.getSelectedIndex() - 1, search.getText(), sort, descending);
        Csv data = csv;
        apply.setEnabled(false);
        buttons();
        status.setText("正在更新…");
        if (sort == -1 && query.filter().isEmpty()) {
            ++ticket;
            if (pending != null) pending.cancel(true);
            display(query, null);
        } else {
            run(delay, () -> query.project(data), result -> display(query, result));
        }
    }

    private void display(Query query, int[] result) {
        if (table.isEditing()) {
            // 不在用户输入时替换编辑行，编辑结束后重新计算。
            table.addPropertyChangeListener("tableCellEditor", new java.beans.PropertyChangeListener() {
                @Override public void propertyChange(java.beans.PropertyChangeEvent event) {
                    table.removePropertyChangeListener("tableCellEditor", this);
                    SwingUtilities.invokeLater(() -> refresh(0));
                }
            });
            return;
        }
        first = query.first();
        order = result;
        model.fireTableDataChanged();
        table.setSort(sort, descending);
        apply.setVisible(sort >= 0);
        controls.revalidate();
        apply.setEnabled(sort >= 0 && query.filter().isEmpty() && result != null && result.length > 1);
        counts();
        buttons();
    }

    private void counts() {
        int shown = model.getRowCount(), total = csv.rows - first;
        String count = shown == total ? String.format("%,d 行", total) : String.format("%,d / %,d 行", shown, total);
        status.setText(count + "      " + csv.columns + " 列");
    }

    private void lock(String message) {
        locked = true;
        table.setEnabled(false);
        controls.enableTools(false);
        status.setText(message);
    }

    private void buttons() {
        int row = table.getSelectedRow(), col = table.getSelectedColumn();
        if (table.isEditing()) location.setText("Shift + Enter 换行     Enter 确认     Esc 取消");
        else if (row >= 0 && row < model.getRowCount() && col >= 0 && col < model.getColumnCount()) {
            location.setText(GridTable.letter(col) + (sourceRow(row) - first + 1) + "      " +
                    model.getValueAt(row, col).length() + " 个字符");
        } else location.setText("");
        boolean plain = !locked && order == null && sort < 0 && search.getText().isEmpty() && row >= 0;
        up.setEnabled(plain && row > 0);
        down.setEnabled(plain && row + 1 < model.getRowCount());
        left.setEnabled(!locked && col > 0);
        right.setEnabled(!locked && col >= 0 && col + 1 < model.getColumnCount());
    }

    private boolean write(Csv.Patch patch) {
        if (!source.replace(version, patch)) {
            if (version != source.stamp()) reload(0);
            else status.setText("无法写入，请检查文件权限");
            return false;
        }
        version = source.stamp();
        return true;
    }

    private void moveRow(int delta) {
        table.commit();
        if (!(delta < 0 ? up : down).isEnabled()) return;
        int row = table.getSelectedRow() + first, col = table.getSelectedColumn();
        Csv.Patch patch = csv.moveRow(row, row + delta);
        if (!write(patch)) return;
        String a = csv.movedValue(row, row + delta), b = csv.movedValue(row + delta, row);
        csv = csv.replaceRow(row, b).replaceRow(row + delta, a);
        model.clear();
        model.fireTableRowsUpdated(Math.min(row, row + delta) - first, Math.max(row, row + delta) - first);
        table.changeSelection(row + delta - first, col, false, false);
        table.requestFocusInWindow();
    }

    private void moveColumn(int delta) {
        table.commit();
        if (!(delta < 0 ? left : right).isEnabled()) return;
        int from = table.getSelectedColumn(), to = from + delta;
        Csv data = csv;
        int row = table.getSelectedRow();
        rewrite(() -> data.moveColumn(from, to), row < 0 ? -1 : sourceRow(row), to);
    }

    private record Rewrite(String text, Csv data) {}

    private void rewrite(Supplier<String> transform, int row, int col) {
        lock("正在写入…");
        int length = source.snapshot().length();
        run(0, () -> {
            String result = transform.get();
            return new Rewrite(result, Csv.parse(result));
        }, result -> {
            if (!write(new Csv.Patch(0, length, result.text))) {
                if (source.stamp() == version) {
                    install(csv, -1, -1);
                    status.setText("无法写入，请检查文件权限");
                }
                return;
            }
            if (col < 0) sort = -1;
            else {
                int from = table.getSelectedColumn();
                int filter = scope.getSelectedIndex() - 1;
                updating = true;
                if (filter == from || filter == col) scope.setSelectedIndex((filter == from ? col : from) + 1);
                if (sort == from || sort == col) sort = sort == from ? col : from;
                updating = false;
            }
            install(result.data, row, col);
        });
    }

    private int sourceRow(int view) {
        return order == null ? view + first : order[view];
    }

    void close() {
        closed = true;
        worker.shutdownNow();
    }

    private final class Model extends AbstractTableModel {
        // 限制已解码行的驻留数量，滚动时按需取值。
        private final String[][] cache = new String[256][];
        private final int[] keys = new int[256];

        void clear() { Arrays.fill(cache, null); }

        @Override public int getColumnCount() { return csv == null ? 0 : csv.columns; }
        @Override public int getRowCount() { return csv == null ? 0 : order == null ? csv.rows - first : order.length; }
        @Override public boolean isCellEditable(int row, int col) { return !locked; }

        @Override public String getValueAt(int row, int col) {
            int r = sourceRow(row), slot = r % cache.length;
            if (cache[slot] == null || keys[slot] != r) {
                cache[slot] = csv.fields(r, true);
                keys[slot] = r;
            }
            return col < cache[slot].length ? cache[slot][col] : "";
        }

        @Override public void setValueAt(Object value, int row, int col) {
            String text = value.toString().replace("\r\n", "\n").replace('\r', '\n');
            if (locked || text.equals(getValueAt(row, col))) return;
            int r = sourceRow(row), offset = csv.offset(r);
            Csv.Patch p = csv.edit(r, col, text);
            if (!write(new Csv.Patch(offset + p.start(), offset + p.end(), p.text()))) return;
            String raw = csv.row(r);
            csv = csv.replaceRow(r, raw.substring(0, p.start()) + p.text() + raw.substring(p.end()));
            cache[r % cache.length] = null;
            fireTableCellUpdated(row, col);
            if (text.indexOf('\n') >= 0 && !lines.isSelected()) lines.doClick(0);
            if (order != null || sort >= 0 || !search.getText().isEmpty()) refresh(0);
            else counts();
        }
    }
}
