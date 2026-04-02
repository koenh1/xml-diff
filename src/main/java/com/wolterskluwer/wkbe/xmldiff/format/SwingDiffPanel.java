package com.wolterskluwer.wkbe.xmldiff.format;

import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import com.wolterskluwer.wkbe.xmldiff.model.StringEdit;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A Swing panel that displays an interactive, side-by-side XML diff view.
 * Uses a {@link JTable} with tree-like expand/collapse behaviour and
 * Catppuccin-inspired dark-theme syntax colouring.
 * <p>
 * Designed for use inside GroovyConsole — return an instance from your
 * script and call {@link #showInFrame()} or use "Visualize Script Results".
 *
 * <pre>
 * def ops = new EventDiffEngine().diff(oldXml, newXml)
 * new SwingDiffPanel(ops).showInFrame()
 * </pre>
 */
public class SwingDiffPanel extends JPanel {

    // ── Catppuccin Mocha palette ─────────────────────────────────────
    private static final Color BG_BASE    = new Color(0x1e1e2e);
    private static final Color BG_HEADER  = new Color(0x181825);
    private static final Color BG_HOVER   = new Color(0x28283d);
    private static final Color BORDER     = new Color(0x313244);
    private static final Color TEXT_BASE  = new Color(0xcdd6f4);
    private static final Color TEXT_SUB   = new Color(0xa6adc8);

    private static final Color BG_INS     = new Color(0x1e2e1e);
    private static final Color BG_DEL     = new Color(0x2e1e1e);
    private static final Color BG_CHG     = new Color(0x2e2e1e);

    // Inline HTML colours
    private static final String C_PUNC  = "#6c7086";
    private static final String C_ENAME = "#89b4fa";
    private static final String C_ANAME = "#cba6f7";
    private static final String C_AVAL  = "#fab387";
    private static final String C_TVAL  = "#cdd6f4";
    private static final String C_INS   = "#a6e3a1";
    private static final String C_DEL   = "#f38ba8";
    private static final String C_CHG   = "#f9e2af";

    // ── Row model ───────────────────────────────────────────────────
    enum DiffType { KEEP, INSERT, REMOVE, CHANGE }
    enum RowKind { START_TAG, END_TAG, LEAF, CONTENT }

    static class DiffRow {
        final RowKind kind;
        final int depth;
        final String leftHtml;
        final String rightHtml;
        final DiffType type;
        boolean expanded;

        DiffRow(RowKind kind, int depth, String leftHtml, String rightHtml,
                DiffType type, boolean expanded) {
            this.kind = kind;
            this.depth = depth;
            this.leftHtml = leftHtml;
            this.rightHtml = rightHtml;
            this.type = type;
            this.expanded = expanded;
        }

        boolean expandable() { return kind == RowKind.START_TAG; }
    }

    // ── Fields ──────────────────────────────────────────────────────
    private final List<DiffRow> allRows;
    private final DiffTableModel tableModel;
    private final JTable table;

    // ── Constructor ─────────────────────────────────────────────────
    public SwingDiffPanel(List<EditOperation> operations) {
        super(new BorderLayout());
        allRows = buildRows(operations);
        tableModel = new DiffTableModel(allRows);
        table = createTable();
        layoutPanel();
    }

    /** Open the panel in a new JFrame. */
    public JFrame showInFrame() {
        return showInFrame("XML Diff");
    }

    /** Open the panel in a new JFrame with the given title. */
    public JFrame showInFrame(String title) {
        JFrame frame = new JFrame(title);
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setContentPane(this);
        frame.setSize(1400, 900);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        return frame;
    }

    // ── Table setup ─────────────────────────────────────────────────
    private JTable createTable() {
        JTable t = new JTable(tableModel);
        t.setFont(new Font("Menlo", Font.PLAIN, 13));
        t.setBackground(BG_BASE);
        t.setForeground(TEXT_BASE);
        t.setGridColor(BORDER);
        t.setRowHeight(22);
        t.setShowHorizontalLines(false);
        t.setShowVerticalLines(true);
        t.setIntercellSpacing(new Dimension(0, 0));
        t.setSelectionBackground(BG_HOVER);
        t.setSelectionForeground(TEXT_BASE);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        t.getTableHeader().setReorderingAllowed(false);

        // Renderers
        DiffCellRenderer renderer = new DiffCellRenderer();
        t.getColumnModel().getColumn(0).setCellRenderer(renderer);
        t.getColumnModel().getColumn(1).setCellRenderer(renderer);

        // Header styling
        t.getTableHeader().setBackground(BG_HEADER);
        t.getTableHeader().setForeground(TEXT_SUB);
        t.getTableHeader().setFont(new Font("Menlo", Font.BOLD, 12));
        t.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));

        // Click to expand/collapse
        t.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int viewRow = t.rowAtPoint(e.getPoint());
                if (viewRow < 0) return;
                int realIdx = tableModel.visibleIndices.get(viewRow);
                DiffRow row = allRows.get(realIdx);
                if (row.expandable()) {
                    row.expanded = !row.expanded;
                    tableModel.recomputeVisible();
                    tableModel.fireTableDataChanged();
                }
            }
        });

        return t;
    }

    private void layoutPanel() {
        setBackground(BG_BASE);

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.getViewport().setBackground(BG_BASE);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());

        add(scrollPane, BorderLayout.CENTER);
    }

    // ── Table model ─────────────────────────────────────────────────
    static class DiffTableModel extends AbstractTableModel {
        private final List<DiffRow> allRows;
        List<Integer> visibleIndices;

        DiffTableModel(List<DiffRow> allRows) {
            this.allRows = allRows;
            recomputeVisible();
        }

        void recomputeVisible() {
            visibleIndices = new ArrayList<>();
            int hideDepth = Integer.MAX_VALUE;
            for (int i = 0; i < allRows.size(); i++) {
                DiffRow row = allRows.get(i);
                if (row.depth <= hideDepth) hideDepth = Integer.MAX_VALUE;
                if (hideDepth < Integer.MAX_VALUE && row.depth > hideDepth) continue;
                visibleIndices.add(i);
                if (row.expandable() && !row.expanded) hideDepth = row.depth;
            }
        }

        DiffRow getRow(int viewRow) {
            return allRows.get(visibleIndices.get(viewRow));
        }

        @Override public int getRowCount() { return visibleIndices.size(); }
        @Override public int getColumnCount() { return 2; }
        @Override public String getColumnName(int col) {
            return col == 0 ? "Original" : "Modified";
        }
        @Override public Object getValueAt(int row, int col) {
            DiffRow r = getRow(row);
            return col == 0 ? r.leftHtml : r.rightHtml;
        }
    }

    // ── Cell renderer ───────────────────────────────────────────────
    class DiffCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable tbl, Object value,
                boolean selected, boolean focused, int row, int col) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    tbl, value, selected, focused, row, col);
            DiffRow r = tableModel.getRow(row);

            // Background based on diff type
            if (!selected) {
                label.setBackground(switch (r.type) {
                    case INSERT -> BG_INS;
                    case REMOVE -> BG_DEL;
                    case CHANGE -> BG_CHG;
                    default -> BG_BASE;
                });
            }

            label.setForeground(TEXT_BASE);
            label.setBorder(col == 0
                    ? BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER)
                    : BorderFactory.createEmptyBorder());

            // The value is already an HTML string
            label.setText(value != null ? value.toString() : "");
            return label;
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  Row building — mirrors HtmlDiffFormatter logic
    // ═══════════════════════════════════════════════════════════════

    private List<DiffRow> buildRows(List<EditOperation> operations) {
        List<DiffRow> rows = new ArrayList<>();
        int depth = 0;
        int i = 0;

        while (i < operations.size()) {
            EditOperation op = operations.get(i);
            XmlEvent ev = primaryEvent(op);

            if (ev instanceof XmlEvent.StartElement) {
                // Collect attributes
                List<EditOperation> attrOps = new ArrayList<>();
                int j = i + 1;
                while (j < operations.size()
                        && primaryEvent(operations.get(j)) instanceof XmlEvent.Attribute) {
                    attrOps.add(operations.get(j));
                    j++;
                }

                if (isLeafElement(operations, j)) {
                    // Leaf: pack start + attrs + content + end into one row
                    List<EditOperation> contentOps = new ArrayList<>();
                    int k = j;
                    while (k < operations.size()
                            && !(primaryEvent(operations.get(k)) instanceof XmlEvent.EndElement)) {
                        contentOps.add(operations.get(k));
                        k++;
                    }
                    EditOperation endOp = k < operations.size() ? operations.get(k) : null;
                    DiffType type = combinedType(op, attrOps, contentOps, endOp);
                    rows.add(new DiffRow(RowKind.LEAF, depth,
                            leafHtml(op, attrOps, contentOps, endOp, true, depth),
                            leafHtml(op, attrOps, contentOps, endOp, false, depth),
                            type, false));
                    i = k + 1;
                } else {
                    // Branch: expandable row
                    DiffType type = hasDiff(op) || attrOps.stream().anyMatch(this::hasDiff)
                            ? DiffType.CHANGE : DiffType.KEEP;
                    rows.add(new DiffRow(RowKind.START_TAG, depth,
                            startTagHtml(op, attrOps, true, depth, true),
                            startTagHtml(op, attrOps, false, depth, true),
                            type, true));
                    depth++;
                    i = j;
                }
            } else if (ev instanceof XmlEvent.EndElement) {
                depth--;
                DiffType type = hasDiff(op) ? typeOf(op) : DiffType.KEEP;
                rows.add(new DiffRow(RowKind.END_TAG, depth,
                        endTagHtml(op, true, depth),
                        endTagHtml(op, false, depth),
                        type, false));
                i++;
            } else {
                // Text, Comment, PI
                DiffType type = hasDiff(op) ? typeOf(op) : DiffType.KEEP;
                rows.add(new DiffRow(RowKind.CONTENT, depth,
                        contentHtml(op, true, depth),
                        contentHtml(op, false, depth),
                        type, false));
                i++;
            }
        }
        return rows;
    }

    // ── HTML builders ───────────────────────────────────────────────

    private String startTagHtml(EditOperation op, List<EditOperation> attrOps,
                                boolean isLeft, int depth, boolean expandable) {
        StringBuilder sb = html(depth);
        sb.append(expandable ? "<b>▼</b> " : "• ");

        XmlEvent.StartElement el = startEl(op, isLeft);
        String dc = diffColor(op, isLeft);
        if (el != null) {
            sb.append(span(dc != null ? dc : C_PUNC, "&lt;"));
            sb.append(span(dc != null ? dc : C_ENAME, esc(qname(el))));
        }
        for (EditOperation attrOp : attrOps) attrHtml(sb, attrOp, isLeft);
        if (el != null) sb.append(span(dc != null ? dc : C_PUNC, "&gt;"));
        return sb.append("</html>").toString();
    }

    private String endTagHtml(EditOperation op, boolean isLeft, int depth) {
        StringBuilder sb = html(depth);
        XmlEvent.EndElement el = endEl(op, isLeft);
        String dc = diffColor(op, isLeft);
        if (el != null) {
            sb.append(span(dc != null ? dc : C_PUNC, "&lt;/"));
            sb.append(span(dc != null ? dc : C_ENAME, esc(qname(el))));
            sb.append(span(dc != null ? dc : C_PUNC, "&gt;"));
        }
        return sb.append("</html>").toString();
    }

    private String leafHtml(EditOperation startOp, List<EditOperation> attrOps,
                            List<EditOperation> contentOps, EditOperation endOp,
                            boolean isLeft, int depth) {
        StringBuilder sb = html(depth);
        sb.append("• ");

        XmlEvent.StartElement el = startEl(startOp, isLeft);
        String dc = diffColor(startOp, isLeft);

        if (el != null) {
            sb.append(span(dc != null ? dc : C_PUNC, "&lt;"));
            sb.append(span(dc != null ? dc : C_ENAME, esc(qname(el))));
        }
        for (EditOperation attrOp : attrOps) attrHtml(sb, attrOp, isLeft);

        if (el != null && contentOps.isEmpty()) {
            sb.append(span(dc != null ? dc : C_PUNC, "/&gt;"));
        } else if (el != null) {
            sb.append(span(dc != null ? dc : C_PUNC, "&gt;"));
            for (EditOperation cop : contentOps) inlineContentHtml(sb, cop, isLeft);
            XmlEvent.EndElement ee = endOp != null ? endEl(endOp, isLeft) : null;
            String edc = endOp != null ? diffColor(endOp, isLeft) : dc;
            if (ee != null) {
                sb.append(span(edc != null ? edc : C_PUNC, "&lt;/"));
                sb.append(span(edc != null ? edc : C_ENAME, esc(qname(ee))));
                sb.append(span(edc != null ? edc : C_PUNC, "&gt;"));
            }
        }
        return sb.append("</html>").toString();
    }

    private String contentHtml(EditOperation op, boolean isLeft, int depth) {
        StringBuilder sb = html(depth);
        sb.append("• ");
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        String dc = diffColor(op, isLeft);
        if (ev instanceof XmlEvent.Text t) {
            sb.append(span(dc != null ? dc : C_TVAL, esc(t.value())));
        } else if (ev instanceof XmlEvent.Comment c) {
            sb.append(span(dc != null ? dc : C_PUNC, "&lt;!--"));
            sb.append(span(dc != null ? dc : C_TVAL, esc(c.value())));
            sb.append(span(dc != null ? dc : C_PUNC, "--&gt;"));
        } else if (ev instanceof XmlEvent.ProcessingInstruction pi) {
            sb.append(span(dc != null ? dc : C_PUNC, "&lt;?"));
            sb.append(span(dc != null ? dc : C_ENAME, esc(pi.name())));
            sb.append(" ").append(span(dc != null ? dc : C_TVAL, esc(pi.value())));
            sb.append(span(dc != null ? dc : C_PUNC, "?&gt;"));
        }
        return sb.append("</html>").toString();
    }

    private void attrHtml(StringBuilder sb, EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Keep k) {
            XmlEvent.Attribute a = (XmlEvent.Attribute) k.event();
            sb.append(" ").append(span(C_ANAME, esc(qname(a))));
            sb.append(span(C_PUNC, "=&quot;"));
            sb.append(span(C_AVAL, esc(a.value())));
            sb.append(span(C_PUNC, "&quot;"));
        } else if (op instanceof EditOperation.Insert ins) {
            if (!isLeft) attrSpan(sb, (XmlEvent.Attribute) ins.event(), C_INS);
        } else if (op instanceof EditOperation.Remove rem) {
            if (isLeft) attrSpan(sb, (XmlEvent.Attribute) rem.event(), C_DEL);
        } else if (op instanceof EditOperation.Rename rn) {
            XmlEvent.Attribute a = (XmlEvent.Attribute) (isLeft ? rn.oldEvent() : rn.newEvent());
            attrSpan(sb, a, C_CHG);
        } else if (op instanceof EditOperation.EditValue ev) {
            XmlEvent.Attribute a = (XmlEvent.Attribute) (isLeft ? ev.oldEvent() : ev.newEvent());
            sb.append(" ").append(span(C_CHG, esc(qname(a))));
            sb.append(span(C_PUNC, "=&quot;"));
            valueEditsHtml(sb, ev.valueEdits(), isLeft);
            sb.append(span(C_PUNC, "&quot;"));
        }
    }

    private void attrSpan(StringBuilder sb, XmlEvent.Attribute a, String color) {
        sb.append(" ").append(span(color, esc(qname(a))));
        sb.append(span(C_PUNC, "=&quot;"));
        sb.append(span(color, esc(a.value())));
        sb.append(span(C_PUNC, "&quot;"));
    }

    private void inlineContentHtml(StringBuilder sb, EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Keep k) {
            sb.append(span(C_TVAL, esc(textOf(k.event()))));
        } else if (op instanceof EditOperation.Insert ins) {
            if (!isLeft) sb.append(span(C_INS, esc(textOf(ins.event()))));
        } else if (op instanceof EditOperation.Remove rem) {
            if (isLeft) sb.append(span(C_DEL, esc(textOf(rem.event()))));
        } else if (op instanceof EditOperation.EditValue ev) {
            valueEditsHtml(sb, ev.valueEdits(), isLeft);
        }
    }

    private void valueEditsHtml(StringBuilder sb, List<StringEdit> edits, boolean isLeft) {
        for (StringEdit edit : edits) {
            if (edit instanceof StringEdit.Keep k) {
                sb.append(span(C_TVAL, esc(k.text())));
            } else if (edit instanceof StringEdit.Insert ins) {
                if (!isLeft) sb.append(span(C_INS, "<u>" + esc(ins.text()) + "</u>"));
            } else if (edit instanceof StringEdit.Remove rem) {
                if (isLeft) sb.append(span(C_DEL, "<s>" + esc(rem.text()) + "</s>"));
            }
        }
    }

    // ── HTML helpers ────────────────────────────────────────────────

    private static StringBuilder html(int depth) {
        StringBuilder sb = new StringBuilder("<html><body style='white-space:nowrap;'>");
        sb.append("&nbsp;".repeat(depth * 3));
        return sb;
    }

    private static String span(String color, String content) {
        return "<font color='" + color + "'>" + content + "</font>";
    }

    private static String esc(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;")
                   .replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ── Event helpers (same as HtmlDiffFormatter) ───────────────────

    private XmlEvent primaryEvent(EditOperation op) {
        if (op instanceof EditOperation.Keep k) return k.event();
        if (op instanceof EditOperation.Insert i) return i.event();
        if (op instanceof EditOperation.Remove r) return r.event();
        if (op instanceof EditOperation.Rename rn) return rn.oldEvent();
        if (op instanceof EditOperation.EditValue ev) return ev.oldEvent();
        throw new IllegalArgumentException("Unknown op: " + op);
    }

    private XmlEvent leftEvent(EditOperation op) {
        if (op instanceof EditOperation.Keep k) return k.event();
        if (op instanceof EditOperation.Insert) return null;
        if (op instanceof EditOperation.Remove r) return r.event();
        if (op instanceof EditOperation.Rename rn) return rn.oldEvent();
        if (op instanceof EditOperation.EditValue ev) return ev.oldEvent();
        return null;
    }

    private XmlEvent rightEvent(EditOperation op) {
        if (op instanceof EditOperation.Keep k) return k.event();
        if (op instanceof EditOperation.Insert i) return i.event();
        if (op instanceof EditOperation.Remove) return null;
        if (op instanceof EditOperation.Rename rn) return rn.newEvent();
        if (op instanceof EditOperation.EditValue ev) return ev.newEvent();
        return null;
    }

    private XmlEvent.StartElement startEl(EditOperation op, boolean isLeft) {
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        return ev instanceof XmlEvent.StartElement se ? se : null;
    }

    private XmlEvent.EndElement endEl(EditOperation op, boolean isLeft) {
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        return ev instanceof XmlEvent.EndElement ee ? ee : null;
    }

    private boolean hasDiff(EditOperation op) {
        return !(op instanceof EditOperation.Keep);
    }

    private DiffType typeOf(EditOperation op) {
        if (op instanceof EditOperation.Insert) return DiffType.INSERT;
        if (op instanceof EditOperation.Remove) return DiffType.REMOVE;
        return DiffType.CHANGE;
    }

    /** Returns a diff colour string for insert/delete/change, or null for keep. */
    private String diffColor(EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Insert) return isLeft ? null : C_INS;
        if (op instanceof EditOperation.Remove) return isLeft ? C_DEL : null;
        if (op instanceof EditOperation.Rename) return C_CHG;
        if (op instanceof EditOperation.EditValue) return C_CHG;
        return null;
    }

    private DiffType combinedType(EditOperation start, List<EditOperation> attrs,
                                  List<EditOperation> content, EditOperation end) {
        if (hasDiff(start)) return typeOf(start);
        for (EditOperation a : attrs) if (hasDiff(a)) return typeOf(a);
        for (EditOperation c : content) if (hasDiff(c)) return typeOf(c);
        if (end != null && hasDiff(end)) return typeOf(end);
        return DiffType.KEEP;
    }

    private boolean isLeafElement(List<EditOperation> ops, int afterAttrs) {
        if (afterAttrs >= ops.size()) return true;
        XmlEvent next = primaryEvent(ops.get(afterAttrs));
        if (next instanceof XmlEvent.EndElement) return true;
        if (next instanceof XmlEvent.StartElement) return false;
        if (afterAttrs + 1 < ops.size())
            return primaryEvent(ops.get(afterAttrs + 1)) instanceof XmlEvent.EndElement;
        return true;
    }

    private String qname(XmlEvent.StartElement el) {
        return el.prefix().isEmpty() ? el.localName() : el.prefix() + ":" + el.localName();
    }
    private String qname(XmlEvent.EndElement el) {
        return el.prefix().isEmpty() ? el.localName() : el.prefix() + ":" + el.localName();
    }
    private String qname(XmlEvent.Attribute a) {
        return a.prefix().isEmpty() ? a.localName() : a.prefix() + ":" + a.localName();
    }
    private String textOf(XmlEvent ev) {
        if (ev instanceof XmlEvent.Text t) return t.value();
        if (ev instanceof XmlEvent.Comment c) return c.value();
        if (ev instanceof XmlEvent.ProcessingInstruction pi) return pi.value();
        return ev.toString();
    }
}
