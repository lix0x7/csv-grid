package local.csvgrid;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;

record Query(int first, int filterColumn, String filter, int sortColumn, boolean descending) {
    // 原序直接使用行号。筛选和排序仅生成源行映射，不调整文档。
    int[] project(Csv csv) {
        if (filter.isEmpty() && sortColumn < 0) return null;
        int[] order = new int[csv.rows - first];
        int n = 0;
        for (int r = first; r < csv.rows; r++) {
            if ((r & 1023) == 0) Csv.checkCancelled();
            if (csv.matches(r, filterColumn, filter)) order[n++] = r;
        }
        if (sortColumn >= 0) {
            Key[] keys = new Key[n];
            boolean numeric = true;
            for (int i = 0; i < n; i++) {
                if ((i & 1023) == 0) Csv.checkCancelled();
                String text = csv.value(order[i], sortColumn);
                BigDecimal number = null;
                if (numeric && !text.isBlank()) {
                    try {
                        number = new BigDecimal(text.trim());
                    } catch (NumberFormatException ignored) {
                        numeric = false;
                    }
                }
                keys[i] = new Key(order[i], text, number);
            }
            Comparator<Key> cmp = numeric
                    ? Comparator.comparing(Key::number, Comparator.nullsLast(Comparator.naturalOrder()))
                    : Comparator.comparing(Key::text, String.CASE_INSENSITIVE_ORDER);
            Comparator<Key> direction = descending ? cmp.reversed() : cmp;
            Arrays.sort(keys, (a, b) -> {
                Csv.checkCancelled();
                return direction.compare(a, b);
            });
            for (int i = 0; i < n; i++) order[i] = keys[i].row;
        }
        return n == order.length ? order : Arrays.copyOf(order, n);
    }

    private record Key(int row, String text, BigDecimal number) {}
}
