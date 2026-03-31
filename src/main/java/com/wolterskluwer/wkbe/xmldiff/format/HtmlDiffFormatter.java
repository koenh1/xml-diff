package com.wolterskluwer.wkbe.xmldiff.format;

import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import com.wolterskluwer.wkbe.xmldiff.model.StringEdit;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Formats a list of {@link EditOperation}s into a self-contained, interactive
 * HTML file with side-by-side XML diff. Elements are rendered in colored XML
 * syntax with collapsible tree nodes.
 */
public class HtmlDiffFormatter {

    // Padding so that "children          " and "children collapsed" are both 18 chars
    private static final String CHILDREN_EXPANDED  = "children          ";
    private static final String CHILDREN_COLLAPSED = "children collapsed";

    private int nextGroupId = 0;
    private final Deque<Integer> groupStack = new ArrayDeque<>();
    private final Set<Integer> diffGroups = new HashSet<>();
    // Each entry: [gid, charOffset, patchType]  patchType: 0=class, 1=arrow
    private final List<int[]> patchPositions = new ArrayList<>();

    public String format(List<EditOperation> operations) {
        nextGroupId = 0;
        groupStack.clear();
        diffGroups.clear();
        patchPositions.clear();
        StringBuilder body = new StringBuilder();
        int i = 0;

        while (i < operations.size()) {
            EditOperation op = operations.get(i);
            XmlEvent ev = primaryEvent(op);

            if (ev instanceof XmlEvent.StartElement) {
                // Collect following attribute operations
                List<EditOperation> attrOps = new ArrayList<>();
                int j = i + 1;
                while (j < operations.size()
                        && primaryEvent(operations.get(j)) instanceof XmlEvent.Attribute) {
                    attrOps.add(operations.get(j));
                    j++;
                }

                if (isLeafElement(operations, j)) {
                    // Leaf: collect inline content + end tag
                    List<EditOperation> contentOps = new ArrayList<>();
                    int k = j;
                    while (k < operations.size()
                            && !(primaryEvent(operations.get(k)) instanceof XmlEvent.EndElement)) {
                        contentOps.add(operations.get(k));
                        k++;
                    }
                    EditOperation endOp = k < operations.size() ? operations.get(k) : null;
                    if (hasDiff(op) || attrOps.stream().anyMatch(this::hasDiff)
                            || contentOps.stream().anyMatch(this::hasDiff)
                            || (endOp != null && hasDiff(endOp))) {
                        markDiffInAncestors();
                    }
                    renderLeafRow(body, op, attrOps, contentOps, endOp);
                    // No stack push: leaf EndElement already consumed (i = k + 1),
                    // no children div was opened, so nothing to close later.
                    i = k + 1;
                } else {
                    // Branch: collapsible
                    int gid = ++nextGroupId;
                    if (hasDiff(op) || attrOps.stream().anyMatch(this::hasDiff)) {
                        markDiffInAncestors();
                    }
                    renderStartTagRow(body, op, attrOps, gid);
                    int classPos = body.length() + 12; // offset of class value after '<div class="'
                    body.append("<div class=\"").append(CHILDREN_EXPANDED).append("\" id=\"g").append(gid).append("\">\n");
                    patchPositions.add(new int[]{gid, classPos, 0});
                    groupStack.push(gid);
                    i = j;
                }
            } else if (ev instanceof XmlEvent.EndElement) {
                int gid = groupStack.isEmpty() ? -1 : groupStack.pop();
                if (gid >= 0) {
                    body.append("</div>\n"); // close children
                    renderEndTagRow(body, op);
                }
                if (hasDiff(op)) {
                    markDiffInAncestors();
                }
                i++;
            } else {
                if (hasDiff(op)) {
                    markDiffInAncestors();
                }
                renderContentRow(body, op);
                i++;
            }
        }

        return buildHtml(body, diffGroups);
    }

    // ---- Row renderers ----

    private void renderStartTagRow(StringBuilder sb, EditOperation op,
                                    List<EditOperation> attrOps, int gid) {
        sb.append("<div class=\"row\">");
        sb.append("<div class=\"cell left\">");
        renderStartTagContent(sb, op, attrOps, gid, true);
        sb.append("</div>");
        sb.append("<div class=\"cell right\">");
        renderStartTagContent(sb, op, attrOps, gid, false);
        sb.append("</div>");
        sb.append("</div>\n");
    }

    private void renderStartTagContent(StringBuilder sb, EditOperation op,
                                        List<EditOperation> attrOps, int gid,
                                        boolean isLeft) {
        // Toggle button — record arrow position for potential patching
        sb.append("<span class=\"toggle\" data-gid=\"").append(gid).append("\">");
        int arrowPos = sb.length() + 5; // offset of 'BC' within '&#x25BC;'
        sb.append("&#x25BC;</span> ");
        patchPositions.add(new int[]{gid, arrowPos, 1});

        String diffClass = diffClass(op, isLeft);
        if (diffClass != null)
            sb.append("<span class=\"").append(diffClass).append("\">");

        // <elementName
        XmlEvent.StartElement el = startElement(op, isLeft);
        if (el != null) {
            sb.append("<span class=\"punc\">&lt;</span>");
            sb.append("<span class=\"ename\">").append(esc(qualifiedName(el))).append("</span>");
        } else {
            sb.append("&nbsp;"); // blank placeholder
        }

        // Render attributes
        for (EditOperation attrOp : attrOps) {
            renderInlineAttr(sb, attrOp, isLeft);
        }

        // Closing >
        if (el != null) {
            sb.append("<span class=\"punc\">&gt;</span>");
        }

        if (diffClass != null)
            sb.append("</span>");
    }

    private void renderEndTagRow(StringBuilder sb, EditOperation op) {
        sb.append("<div class=\"row\">");
        sb.append("<div class=\"cell left\">");
        renderEndTagContent(sb, op, true);
        sb.append("</div>");
        sb.append("<div class=\"cell right\">");
        renderEndTagContent(sb, op, false);
        sb.append("</div>");
        sb.append("</div>\n");
    }

    private void renderEndTagContent(StringBuilder sb, EditOperation op, boolean isLeft) {
        String diffClass = diffClass(op, isLeft);
        XmlEvent.EndElement el = endElement(op, isLeft);

        if (diffClass != null)
            sb.append("<span class=\"").append(diffClass).append("\">");

        if (el != null) {
            sb.append("<span class=\"punc\">&lt;/</span>");
            sb.append("<span class=\"ename\">").append(esc(qualifiedName(el))).append("</span>");
            sb.append("<span class=\"punc\">&gt;</span>");
        }

        if (diffClass != null)
            sb.append("</span>");
    }

    private void renderLeafRow(StringBuilder sb, EditOperation startOp,
                                List<EditOperation> attrOps,
                                List<EditOperation> contentOps,
                                EditOperation endOp) {
        sb.append("<div class=\"row\">");
        sb.append("<div class=\"cell left\">");
        renderLeafContent(sb, startOp, attrOps, contentOps, endOp, true);
        sb.append("</div>");
        sb.append("<div class=\"cell right\">");
        renderLeafContent(sb, startOp, attrOps, contentOps, endOp, false);
        sb.append("</div>");
        sb.append("</div>\n");
    }

    private void renderLeafContent(StringBuilder sb, EditOperation startOp,
                                    List<EditOperation> attrOps,
                                    List<EditOperation> contentOps,
                                    EditOperation endOp,
                                    boolean isLeft) {
        sb.append("<span class=\"leaf\">&#x2022;</span> ");

        // Determine if whole element is inserted/removed
        String startDiff = diffClass(startOp, isLeft);
        XmlEvent.StartElement el = startElement(startOp, isLeft);

        if (startDiff != null)
            sb.append("<span class=\"").append(startDiff).append("\">");

        if (el != null) {
            sb.append("<span class=\"punc\">&lt;</span>");
            sb.append("<span class=\"ename\">").append(esc(qualifiedName(el))).append("</span>");
        }

        if (startDiff != null)
            sb.append("</span>");

        // Attributes
        for (EditOperation attrOp : attrOps) {
            renderInlineAttr(sb, attrOp, isLeft);
        }

        if (el != null && contentOps.isEmpty()) {
            // Self-closing
            if (startDiff != null)
                sb.append("<span class=\"").append(startDiff).append("\">");
            sb.append("<span class=\"punc\">/&gt;</span>");
            if (startDiff != null)
                sb.append("</span>");
        } else if (el != null) {
            if (startDiff != null)
                sb.append("<span class=\"").append(startDiff).append("\">");
            sb.append("<span class=\"punc\">&gt;</span>");
            if (startDiff != null)
                sb.append("</span>");

            // Inline content
            for (EditOperation cop : contentOps) {
                renderInlineContent(sb, cop, isLeft);
            }

            // End tag
            String endDiff = endOp != null ? diffClass(endOp, isLeft) : startDiff;
            XmlEvent.EndElement endEl = endOp != null ? endElement(endOp, isLeft) : null;

            if (endDiff != null)
                sb.append("<span class=\"").append(endDiff).append("\">");
            if (endEl != null) {
                sb.append("<span class=\"punc\">&lt;/</span>");
                sb.append("<span class=\"ename\">").append(esc(qualifiedName(endEl))).append("</span>");
                sb.append("<span class=\"punc\">&gt;</span>");
            }
            if (endDiff != null)
                sb.append("</span>");
        }
    }

    private void renderInlineAttr(StringBuilder sb, EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Keep keep) {
            XmlEvent.Attribute a = (XmlEvent.Attribute) keep.event();
            sb.append(" <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
            sb.append("<span class=\"punc\">=&quot;</span>");
            sb.append("<span class=\"aval\">").append(esc(a.value())).append("</span>");
            sb.append("<span class=\"punc\">&quot;</span>");
        } else if (op instanceof EditOperation.Insert ins) {
            if (!isLeft) {
                XmlEvent.Attribute a = (XmlEvent.Attribute) ins.event();
                sb.append("<span class=\"diff-ins\"> <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
                sb.append("<span class=\"punc\">=&quot;</span>");
                sb.append("<span class=\"aval\">").append(esc(a.value())).append("</span>");
                sb.append("<span class=\"punc\">&quot;</span></span>");
            }
        } else if (op instanceof EditOperation.Remove rem) {
            if (isLeft) {
                XmlEvent.Attribute a = (XmlEvent.Attribute) rem.event();
                sb.append("<span class=\"diff-del\"> <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
                sb.append("<span class=\"punc\">=&quot;</span>");
                sb.append("<span class=\"aval\">").append(esc(a.value())).append("</span>");
                sb.append("<span class=\"punc\">&quot;</span></span>");
            }
        } else if (op instanceof EditOperation.Rename rename) {
            XmlEvent.Attribute a = isLeft
                    ? (XmlEvent.Attribute) rename.oldEvent()
                    : (XmlEvent.Attribute) rename.newEvent();
            sb.append("<span class=\"diff-chg\"> <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
            sb.append("<span class=\"punc\">=&quot;</span>");
            sb.append("<span class=\"aval\">").append(esc(a.value())).append("</span>");
            sb.append("<span class=\"punc\">&quot;</span></span>");
        } else if (op instanceof EditOperation.EditValue ev) {
            XmlEvent.Attribute oldA = (XmlEvent.Attribute) ev.oldEvent();
            XmlEvent.Attribute newA = (XmlEvent.Attribute) ev.newEvent();
            XmlEvent.Attribute a = isLeft ? oldA : newA;
            boolean namesDiffer = !oldA.sameTypeAndName(newA);

            sb.append("<span class=\"diff-chg\">");
            if (namesDiffer) {
                sb.append(" <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
            } else {
                sb.append(" <span class=\"aname\">").append(esc(qualifiedName(a))).append("</span>");
            }
            sb.append("<span class=\"punc\">=&quot;</span>");

            // Character-level diff in value
            sb.append("<span class=\"aval\">");
            for (StringEdit edit : ev.valueEdits()) {
                if (edit instanceof StringEdit.Keep k) {
                    sb.append(esc(k.text()));
                } else if (edit instanceof StringEdit.Insert ins) {
                    if (!isLeft)
                        sb.append("<span class=\"diff-ins\">").append(esc(ins.text())).append("</span>");
                } else if (edit instanceof StringEdit.Remove rem) {
                    if (isLeft)
                        sb.append("<span class=\"diff-del\">").append(esc(rem.text())).append("</span>");
                }
            }
            sb.append("</span>");
            sb.append("<span class=\"punc\">&quot;</span></span>");
        }
    }

    private void renderInlineContent(StringBuilder sb, EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Keep keep) {
            sb.append("<span class=\"tval\">").append(esc(textOf(keep.event()))).append("</span>");
        } else if (op instanceof EditOperation.Insert ins) {
            if (!isLeft)
                sb.append("<span class=\"diff-ins\"><span class=\"tval\">").append(esc(textOf(ins.event()))).append("</span></span>");
        } else if (op instanceof EditOperation.Remove rem) {
            if (isLeft)
                sb.append("<span class=\"diff-del\"><span class=\"tval\">").append(esc(textOf(rem.event()))).append("</span></span>");
        } else if (op instanceof EditOperation.EditValue ev) {
            sb.append("<span class=\"diff-chg\"><span class=\"tval\">");
            for (StringEdit edit : ev.valueEdits()) {
                if (edit instanceof StringEdit.Keep k) {
                    sb.append(esc(k.text()));
                } else if (edit instanceof StringEdit.Insert ins) {
                    if (!isLeft)
                        sb.append("<span class=\"diff-ins\">").append(esc(ins.text())).append("</span>");
                } else if (edit instanceof StringEdit.Remove rem) {
                    if (isLeft)
                        sb.append("<span class=\"diff-del\">").append(esc(rem.text())).append("</span>");
                }
            }
            sb.append("</span></span>");
        }
    }

    private void renderContentRow(StringBuilder sb, EditOperation op) {
        sb.append("<div class=\"row\">");
        sb.append("<div class=\"cell left\">");
        renderContentCell(sb, op, true);
        sb.append("</div>");
        sb.append("<div class=\"cell right\">");
        renderContentCell(sb, op, false);
        sb.append("</div>");
        sb.append("</div>\n");
    }

    private void renderContentCell(StringBuilder sb, EditOperation op, boolean isLeft) {
        sb.append("<span class=\"leaf\">&#x2022;</span> ");
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        String diffClass = diffClass(op, isLeft);

        if (diffClass != null)
            sb.append("<span class=\"").append(diffClass).append("\">");

        if (ev instanceof XmlEvent.Text t) {
            sb.append("<span class=\"tval\">").append(esc(t.value())).append("</span>");
        } else if (ev instanceof XmlEvent.Comment c) {
            sb.append("<span class=\"punc\">&lt;!--</span>");
            sb.append("<span class=\"tval\">").append(esc(c.value())).append("</span>");
            sb.append("<span class=\"punc\">--&gt;</span>");
        } else if (ev instanceof XmlEvent.ProcessingInstruction pi) {
            sb.append("<span class=\"punc\">&lt;?</span>");
            sb.append("<span class=\"ename\">").append(esc(pi.name())).append("</span> ");
            sb.append("<span class=\"tval\">").append(esc(pi.value())).append("</span>");
            sb.append("<span class=\"punc\">?&gt;</span>");
        } else if (ev == null) {
            sb.append("&nbsp;");
        }


        if (diffClass != null)
            sb.append("</span>");
    }

    // ---- Diff tracking ----

    private boolean hasDiff(EditOperation op) {
        return !(op instanceof EditOperation.Keep);
    }

    private void markDiffInAncestors() {
        for (int gid : groupStack) {
            if (gid >= 0) diffGroups.add(gid);
        }
    }

    // ---- Helpers ----

    private boolean isLeafElement(List<EditOperation> ops, int afterAttrsIndex) {
        if (afterAttrsIndex >= ops.size()) return true;
        XmlEvent next = primaryEvent(ops.get(afterAttrsIndex));
        if (next instanceof XmlEvent.EndElement) return true;
        if (next instanceof XmlEvent.StartElement) return false;
        // One content node followed by EndElement?
        if (afterAttrsIndex + 1 < ops.size()) {
            return primaryEvent(ops.get(afterAttrsIndex + 1)) instanceof XmlEvent.EndElement;
        }
        return true;
    }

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

    private XmlEvent.StartElement startElement(EditOperation op, boolean isLeft) {
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        return ev instanceof XmlEvent.StartElement se ? se : null;
    }

    private XmlEvent.EndElement endElement(EditOperation op, boolean isLeft) {
        XmlEvent ev = isLeft ? leftEvent(op) : rightEvent(op);
        return ev instanceof XmlEvent.EndElement ee ? ee : null;
    }

    private String diffClass(EditOperation op, boolean isLeft) {
        if (op instanceof EditOperation.Insert) return isLeft ? null : "diff-ins";
        if (op instanceof EditOperation.Remove) return isLeft ? "diff-del" : null;
        if (op instanceof EditOperation.Rename) return "diff-chg";
        if (op instanceof EditOperation.EditValue) return "diff-chg";
        return null;
    }

    private String qualifiedName(XmlEvent.StartElement el) {
        return el.prefix().isEmpty() ? el.localName()
                : el.prefix() + ":" + el.localName();
    }

    private String qualifiedName(XmlEvent.EndElement el) {
        return el.prefix().isEmpty() ? el.localName()
                : el.prefix() + ":" + el.localName();
    }

    private String qualifiedName(XmlEvent.Attribute a) {
        return a.prefix().isEmpty() ? a.localName()
                : a.prefix() + ":" + a.localName();
    }

    private String textOf(XmlEvent event) {
        if (event instanceof XmlEvent.Text t) return t.value();
        if (event instanceof XmlEvent.Comment c) return c.value();
        if (event instanceof XmlEvent.ProcessingInstruction pi) return pi.value();
        return event.toString();
    }

    static String esc(String text) {
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;");
    }

    // Keep old name for test compatibility
    static String escapeHtml(String text) {
        return esc(text);
    }

    private String buildHtml(StringBuilder bodyContent, Set<Integer> diffGroups) {
        // Patch collapsed groups in-place — O(K) since all replacements are same-length
        for (int[] patch : patchPositions) {
            int gid = patch[0];
            int offset = patch[1];
            int type = patch[2];
            if (!diffGroups.contains(gid)) {
                if (type == 0) {
                    // Replace "children          " with "children collapsed"
                    bodyContent.replace(offset, offset + CHILDREN_COLLAPSED.length(), CHILDREN_COLLAPSED);
                } else {
                    // Replace "BC" with "B6" in &#x25BC;
                    bodyContent.replace(offset, offset + 2, "B6");
                }
            }
        }

        return "<!DOCTYPE html>\n"
            + "<html lang=\"en\">\n<head>\n"
            + "<meta charset=\"UTF-8\">\n"
            + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n"
            + "<title>XML Diff</title>\n"
            + "<style>\n"
            + "* { margin:0; padding:0; box-sizing:border-box; }\n"
            + "body { font-family:'Menlo','Monaco','Courier New',monospace; font-size:13px; background:#1e1e2e; color:#cdd6f4; }\n"
            + ".header { background:#181825; padding:12px 20px; border-bottom:1px solid #313244; }\n"
            + ".header h1 { font-size:16px; font-weight:600; }\n"
            + ".panels-header { display:flex; width:100%; }\n"
            + ".panels-header>div { flex:1; font-weight:600; color:#a6adc8; padding:8px 16px; background:#181825; border-bottom:1px solid #313244; font-size:12px; text-transform:uppercase; letter-spacing:0.5px; }\n"
            + ".panels-header>div:first-child { border-right:1px solid #313244; }\n"
            + ".diff-body { }\n"
            + ".row { display:flex; width:100%; }\n"
            + ".cell { flex:1; min-width:0; padding:1px 8px; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; line-height:1.5; }\n"
            + ".cell.left { border-right:1px solid #313244; }\n"
            + ".row:hover .cell { background:rgba(205,214,244,0.03); }\n"
            + ".children { margin-left:1em; }\n"
            // XML syntax coloring
            + ".punc { color:#6c7086; }\n"
            + ".ename { color:#89b4fa; }\n"
            + ".aname { color:#cba6f7; }\n"
            + ".aval { color:#fab387; font-weight:600; }\n"
            + ".tval { color:#cdd6f4; font-weight:600; }\n"
            // Toggle
            + ".toggle { cursor:pointer; display:inline-block; width:1em; text-align:center; color:#6c7086; user-select:none; font-size:10px; }\n"
            + ".toggle:hover { color:#cdd6f4; }\n"
            + ".leaf { display:inline-block; width:1em; text-align:center; color:#313244; font-size:8px; }\n"
            // Diff highlighting
            + ".diff-ins { background:rgba(166,227,161,0.12); }\n"
            + ".diff-ins .ename, .diff-ins .aname { color:#a6e3a1; }\n"
            + ".diff-ins .aval, .diff-ins .tval { color:#a6e3a1; }\n"
            + ".diff-ins .punc { color:rgba(166,227,161,0.6); }\n"
            + ".diff-del { background:rgba(243,139,168,0.12); text-decoration:line-through; text-decoration-color:rgba(243,139,168,0.4); }\n"
            + ".diff-del .ename, .diff-del .aname { color:#f38ba8; }\n"
            + ".diff-del .aval, .diff-del .tval { color:#f38ba8; }\n"
            + ".diff-del .punc { color:rgba(243,139,168,0.5); }\n"
            + ".diff-chg { background:rgba(249,226,175,0.08); }\n"
            + ".diff-chg .ename, .diff-chg .aname { color:#f9e2af; }\n"
            + ".diff-chg .aval, .diff-chg .tval { color:#f9e2af; }\n"
            + ".diff-chg .punc { color:rgba(249,226,175,0.5); }\n"
            + ".collapsed { display:none; }\n"
            + "</style>\n"
            + "</head>\n<body>\n"
            + "<div class=\"header\"><h1>XML Diff</h1></div>\n"
            + "<div class=\"panels-header\">" 
            + "<div style=\"border-right:1px solid #313244\">Original</div>"
            + "<div>Modified</div></div>\n"
            + "<div class=\"diff-body\">\n"
            + bodyContent
            + "</div>\n"
            + "<script>\n"
            + "function toggle(id){\n"
            + "  var el=document.getElementById('g'+id);\n"
            + "  if(!el)return;\n"
            + "  var collapsed=el.classList.toggle('collapsed');\n"
            + "  var arrow=collapsed?'\\u25B6':'\\u25BC';\n"
            + "  var row=el.previousElementSibling;\n"
            + "  if(row){row.querySelectorAll('.toggle[data-gid]').forEach(function(t){t.innerHTML=arrow;});}\n"
            + "}\n"
            + "document.addEventListener('click',function(e){\n"
            + "  if(e.target.classList.contains('toggle')){\n"
            + "    var gid=e.target.getAttribute('data-gid');\n"
            + "    if(gid)toggle(parseInt(gid));\n"
            + "  }\n"
            + "});\n"
            + "</script>\n"
            + "</body>\n</html>\n";
    }
}
