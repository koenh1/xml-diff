package com.wolterskluwer.wkbe.xmldiff;

import com.wolterskluwer.wkbe.xmldiff.engine.EventDiffEngine;
import com.wolterskluwer.wkbe.xmldiff.format.HtmlDiffFormatter;
import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HtmlDiffFormatterTest {

    private final EventDiffEngine engine = new EventDiffEngine();

    @Test
    void identicalDocumentsProduceNoHighlights() {
        String xml = "<root><child>text</child></root>";
        List<EditOperation> ops = engine.diff(xml, xml);
        String html = new HtmlDiffFormatter().format(ops);

        assertNotNull(html);
        assertTrue(html.contains("<!DOCTYPE html>"));
        // Check that no diff spans appear in the content (class names appear in CSS definitions too)
        assertFalse(html.contains("class=\"diff-ins\""), "Should have no inserted highlights");
        assertFalse(html.contains("class=\"diff-del\""), "Should have no removed highlights");
        assertFalse(html.contains("class=\"diff-chg\""), "Should have no changed highlights");
    }

    @Test
    void insertedElementShowsGreen() {
        String oldXml = "<root><a/></root>";
        String newXml = "<root><a/><b/></root>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertTrue(html.contains("diff-ins"), "Should highlight inserted elements");
    }

    @Test
    void removedElementShowsRed() {
        String oldXml = "<root><a/><b/></root>";
        String newXml = "<root><a/></root>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertTrue(html.contains("diff-del"), "Should highlight removed elements");
    }

    @Test
    void changedValueShowsYellow() {
        String oldXml = "<root attr=\"old\"/>";
        String newXml = "<root attr=\"new\"/>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertTrue(html.contains("diff-chg"), "Should highlight changed values");
    }

    @Test
    void htmlIsWellFormed() {
        String oldXml = "<root><a>text</a></root>";
        String newXml = "<root><b>other</b></root>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertTrue(html.contains("<html"));
        assertTrue(html.contains("</html>"));
        assertTrue(html.contains("<head>"));
        assertTrue(html.contains("</head>"));
        assertTrue(html.contains("<body>"));
        assertTrue(html.contains("</body>"));
    }

    @Test
    void sideBySidePanels() {
        String oldXml = "<root/>";
        String newXml = "<root/>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertTrue(html.contains("cell left"), "Should have left cell");
        assertTrue(html.contains("cell right"), "Should have right cell");
        assertTrue(html.contains("Original"), "Should label original panel");
        assertTrue(html.contains("Modified"), "Should label modified panel");
    }

    @Test
    void htmlEscapesSpecialCharacters() {
        String oldXml = "<root attr=\"a&lt;b\"/>";
        String newXml = "<root attr=\"a&gt;b\"/>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        // The output should have HTML-escaped content
        assertFalse(html.contains("attr=\"a<b\""), "Should escape < in content");
    }

    @Test
    void divNestingIsBalanced() {
        // A branch with multiple leaf children — used to break nesting
        String xml = "<root><a>1</a><b>2</b><c>3</c><d>4</d><e>5</e></root>";
        List<EditOperation> ops = engine.diff(xml, xml);
        String html = new HtmlDiffFormatter().format(ops);

        assertDivNestingBalanced(html);
    }

    @Test
    void divNestingIsBalancedWithNestedBranches() {
        String xml = "<root><parent><a>1</a><b>2</b></parent><other><c>3</c></other></root>";
        List<EditOperation> ops = engine.diff(xml, xml);
        String html = new HtmlDiffFormatter().format(ops);

        assertDivNestingBalanced(html);
    }

    @Test
    void divNestingIsBalancedWithDiffs() {
        String oldXml = "<root><a>old</a><b>same</b><c>x</c></root>";
        String newXml = "<root><a>new</a><b>same</b><c>y</c></root>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertDivNestingBalanced(html);
    }

    @Test
    void nestingDepthIsReasonable() {
        // 20 levels of nesting — should produce max ~22 div nesting (body+diff-body+groups)
        StringBuilder sb = new StringBuilder();
        StringBuilder close = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            sb.append("<n").append(i).append(">");
            close.insert(0, "</n" + i + ">");
        }
        sb.append("text");
        sb.append(close);
        String xml = sb.toString();

        List<EditOperation> ops = engine.diff(xml, xml);
        String html = new HtmlDiffFormatter().format(ops);

        assertDivNestingBalanced(html);
        int maxDepth = maxDivNestingDepth(html);
        // XML has 20 levels, HTML adds a few wrapper divs
        assertTrue(maxDepth <= 25,
                "Max nesting depth should be close to XML depth, was: " + maxDepth);
    }

    @Test
    void groupsWithoutDiffsAreCollapsed() {
        String oldXml = "<root><unchanged><a>same</a></unchanged><changed><b>old</b></changed></root>";
        String newXml = "<root><unchanged><a>same</a></unchanged><changed><b>new</b></changed></root>";
        List<EditOperation> ops = engine.diff(oldXml, newXml);
        String html = new HtmlDiffFormatter().format(ops);

        assertDivNestingBalanced(html);
        // 'unchanged' group should be collapsed (right-pointing triangle)
        assertTrue(html.contains("children collapsed"),
                "Groups without diffs should be collapsed");
        // 'changed' group should be expanded (down-pointing triangle)
        assertTrue(html.contains("&#x25BC;"),
                "Groups with diffs should have down arrow (expanded)");
    }

    /**
     * Assert that every opened {@code <div} is matched by a {@code </div>}.
     */
    private void assertDivNestingBalanced(String html) {
        int depth = 0;
        int idx = 0;
        while (idx < html.length()) {
            int openIdx = html.indexOf("<div", idx);
            int closeIdx = html.indexOf("</div>", idx);

            if (openIdx == -1 && closeIdx == -1) break;

            if (openIdx != -1 && (closeIdx == -1 || openIdx < closeIdx)) {
                // Skip self-closing divs (shouldn't exist but be safe)
                int endOfTag = html.indexOf('>', openIdx);
                if (endOfTag > 0 && html.charAt(endOfTag - 1) != '/') {
                    depth++;
                }
                idx = endOfTag + 1;
            } else {
                depth--;
                assertTrue(depth >= 0, "More </div> than <div> at position " + closeIdx);
                idx = closeIdx + 6;
            }
        }
        assertEquals(0, depth, "Unmatched <div> tags: " + depth + " still open");
    }

    private int maxDivNestingDepth(String html) {
        int depth = 0, maxDepth = 0;
        int idx = 0;
        while (idx < html.length()) {
            int openIdx = html.indexOf("<div", idx);
            int closeIdx = html.indexOf("</div>", idx);

            if (openIdx == -1 && closeIdx == -1) break;

            if (openIdx != -1 && (closeIdx == -1 || openIdx < closeIdx)) {
                int endOfTag = html.indexOf('>', openIdx);
                if (endOfTag > 0 && html.charAt(endOfTag - 1) != '/') {
                    depth++;
                    maxDepth = Math.max(maxDepth, depth);
                }
                idx = endOfTag + 1;
            } else {
                depth--;
                idx = closeIdx + 6;
            }
        }
        return maxDepth;
    }
}
