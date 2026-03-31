package com.wolterskluwer.wkbe.xmldiff;

import com.wolterskluwer.wkbe.xmldiff.engine.EventDiffEngine;
import com.wolterskluwer.wkbe.xmldiff.engine.StringDiffEngine;
import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import com.wolterskluwer.wkbe.xmldiff.model.StringEdit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiffEngineTest {

    @Nested
    class StringDiffTests {

        private final StringDiffEngine engine = new StringDiffEngine();

        @Test
        void identicalStrings() {
            List<StringEdit> edits = engine.diff("hello", "hello");
            assertEquals(1, edits.size());
            assertInstanceOf(StringEdit.Keep.class, edits.get(0));
            assertEquals("hello", ((StringEdit.Keep) edits.get(0)).text());
        }

        @Test
        void emptyToNonEmpty() {
            List<StringEdit> edits = engine.diff("", "abc");
            assertEquals(1, edits.size());
            assertInstanceOf(StringEdit.Insert.class, edits.get(0));
            assertEquals("abc", ((StringEdit.Insert) edits.get(0)).text());
        }

        @Test
        void nonEmptyToEmpty() {
            List<StringEdit> edits = engine.diff("abc", "");
            assertEquals(1, edits.size());
            assertInstanceOf(StringEdit.Remove.class, edits.get(0));
            assertEquals("abc", ((StringEdit.Remove) edits.get(0)).text());
        }

        @Test
        void insertionInMiddle() {
            List<StringEdit> edits = engine.diff("ac", "abc");
            // Should have: Keep("a"), Insert("b"), Keep("c")
            String reconstructed = applyStringEditsNew(edits);
            assertEquals("abc", reconstructed);

            String originalReconstructed = applyStringEditsOld(edits);
            assertEquals("ac", originalReconstructed);
        }

        @Test
        void deletion() {
            List<StringEdit> edits = engine.diff("abc", "ac");
            String reconstructed = applyStringEditsNew(edits);
            assertEquals("ac", reconstructed);

            String originalReconstructed = applyStringEditsOld(edits);
            assertEquals("abc", originalReconstructed);
        }

        @Test
        void replacement() {
            List<StringEdit> edits = engine.diff("hello", "jello");
            String reconstructed = applyStringEditsNew(edits);
            assertEquals("jello", reconstructed);
        }

        private String applyStringEditsNew(List<StringEdit> edits) {
            StringBuilder sb = new StringBuilder();
            for (StringEdit edit : edits) {
                if (edit instanceof StringEdit.Keep k) sb.append(k.text());
                else if (edit instanceof StringEdit.Insert i) sb.append(i.text());
                // Remove: skip
            }
            return sb.toString();
        }

        private String applyStringEditsOld(List<StringEdit> edits) {
            StringBuilder sb = new StringBuilder();
            for (StringEdit edit : edits) {
                if (edit instanceof StringEdit.Keep k) sb.append(k.text());
                else if (edit instanceof StringEdit.Remove r) sb.append(r.text());
                // Insert: skip
            }
            return sb.toString();
        }
    }

    @Nested
    class EventDiffTests {

        private final EventDiffEngine engine = new EventDiffEngine();

        @Test
        void identicalDocuments() {
            String xml = "<root><child attr=\"val\">text</child></root>";
            List<EditOperation> ops = engine.diff(xml, xml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "All operations should be Keep for identical documents");
        }

        @Test
        void addedElement() {
            String oldXml = "<root><a/></root>";
            String newXml = "<root><a/><b/></root>";
            List<EditOperation> ops = engine.diff(oldXml, newXml);

            long inserts = ops.stream().filter(op -> op instanceof EditOperation.Insert).count();
            assertTrue(inserts > 0, "Should have at least one Insert operation");
        }

        @Test
        void removedElement() {
            String oldXml = "<root><a/><b/></root>";
            String newXml = "<root><a/></root>";
            List<EditOperation> ops = engine.diff(oldXml, newXml);

            long removes = ops.stream().filter(op -> op instanceof EditOperation.Remove).count();
            assertTrue(removes > 0, "Should have at least one Remove operation");
        }

        @Test
        void changedAttributeValue() {
            String oldXml = "<root attr=\"old\"/>";
            String newXml = "<root attr=\"new\"/>";
            List<EditOperation> ops = engine.diff(oldXml, newXml);

            long editValues = ops.stream().filter(op -> op instanceof EditOperation.EditValue).count();
            assertTrue(editValues > 0, "Should have an EditValue for the changed attribute");
        }

        @Test
        void changedTextContent() {
            String oldXml = "<root>old text</root>";
            String newXml = "<root>new text</root>";
            List<EditOperation> ops = engine.diff(oldXml, newXml);

            long editValues = ops.stream().filter(op -> op instanceof EditOperation.EditValue).count();
            assertTrue(editValues > 0, "Should have an EditValue for the changed text");
        }

        @Test
        void renamedElement() {
            String oldXml = "<root><old/></root>";
            String newXml = "<root><new/></root>";
            List<EditOperation> ops = engine.diff(oldXml, newXml);

            // StartElement old→new and EndElement old→new should be Rename
            long renames = ops.stream().filter(op -> op instanceof EditOperation.Rename).count();
            assertTrue(renames > 0, "Should have Rename operations for renamed element");
        }

        @Test
        void emptyDocuments() {
            String xml1 = "<root/>";
            String xml2 = "<root/>";
            List<EditOperation> ops = engine.diff(xml1, xml2);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep));
        }

        @Test
        void complexDiff() {
            String oldXml = """
                    <catalog>
                        <book id="1">
                            <title>Old Title</title>
                            <price>10.00</price>
                        </book>
                        <book id="2">
                            <title>Remove Me</title>
                        </book>
                    </catalog>
                    """;
            String newXml = """
                    <catalog>
                        <book id="1">
                            <title>New Title</title>
                            <price>12.50</price>
                        </book>
                        <book id="3">
                            <title>Added Book</title>
                        </book>
                    </catalog>
                    """;
            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertFalse(ops.isEmpty(), "Should have operations for a complex diff");
            // Verify it contains multiple operation types
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.Keep));
        }
    }

    @Nested
    class ConfiguredDiffTests {

        @Test
        void unorderedChildrenReorderedProducesAllKeep() {
            DiffConfig config = DiffConfig.builder()
                    .unorderedElement("parent")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<parent><a>1</a><b>2</b><c>3</c></parent>";
            String newXml = "<parent><c>3</c><a>1</a><b>2</b></parent>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Reordering children of an unordered element should produce all Keep: " + ops);
        }

        @Test
        void unorderedChildrenWithActualDiff() {
            DiffConfig config = DiffConfig.builder()
                    .unorderedElement("parent")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<parent><a>1</a><b>2</b></parent>";
            String newXml = "<parent><b>2</b><a>CHANGED</a></parent>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            // Children are reordered, but <a>'s text differs
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.EditValue),
                    "Should detect the text change inside <a>");
        }

        @Test
        void whitespaceNormalizationForText() {
            DiffConfig config = DiffConfig.builder()
                    .normalizeWhitespace("root")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<root>hello   world</root>";
            String newXml = "<root>hello world</root>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Normalized whitespace should produce all Keep: " + ops);
        }

        @Test
        void whitespaceNormalizationForAttribute() {
            DiffConfig config = DiffConfig.builder()
                    .normalizeAttributeWhitespace("attr")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<root attr=\"hello   world\"/>";
            String newXml = "<root attr=\"hello world\"/>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Normalized attribute whitespace should produce all Keep: " + ops);
        }

        @Test
        void normalizeAllWhitespace() {
            DiffConfig config = DiffConfig.builder()
                    .normalizeAllWhitespace()
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<root attr=\"  a  b  \"><child>  x  y  </child></root>";
            String newXml = "<root attr=\"a b\"><child>x y</child></root>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Normalize-all should produce all Keep: " + ops);
        }

        @Test
        void unorderedWithNamespace() {
            DiffConfig config = DiffConfig.builder()
                    .unorderedElement("{http://example.com}items")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<items xmlns=\"http://example.com\"><a/><b/></items>";
            String newXml = "<items xmlns=\"http://example.com\"><b/><a/></items>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Namespace-qualified unordered should produce all Keep: " + ops);
        }

        @Test
        void matchByNameOnlyProducesInsertRemoveInsteadOfRename() {
            DiffConfig config = DiffConfig.builder()
                    .matchByNameOnly()
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = "<root><old/></root>";
            String newXml = "<root><new/></root>";

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            // With matchByNameOnly, <old> and <new> should NOT match as a rename
            long renames = ops.stream().filter(op -> op instanceof EditOperation.Rename).count();
            assertEquals(0, renames,
                    "matchByNameOnly should prevent renames: " + ops);
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.Insert),
                    "Should have Insert for <new>: " + ops);
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.Remove),
                    "Should have Remove for <old>: " + ops);
        }
    }

    @Nested
    class AnchoredDiffTests {

        /** Default engine uses id/xml:id anchor attributes. */
        private EventDiffEngine anchoredEngine() {
            return new EventDiffEngine(DiffConfig.builder().build());
        }

        /** Engine with anchoring disabled entirely. */
        private EventDiffEngine plainEngine() {
            return new EventDiffEngine(DiffConfig.builder().noAnchors().build());
        }

        @Test
        void anchoredDiffProducesSameKeepRemoveInsertCounts() {
            String oldXml = """
                    <catalog>
                        <book id="1">
                            <title>Old Title</title>
                            <price>10.00</price>
                        </book>
                        <book id="2">
                            <title>Remove Me</title>
                        </book>
                    </catalog>
                    """;
            String newXml = """
                    <catalog>
                        <book id="1">
                            <title>New Title</title>
                            <price>12.50</price>
                        </book>
                        <book id="3">
                            <title>Added Book</title>
                        </book>
                    </catalog>
                    """;

            List<EditOperation> plainOps = plainEngine().diff(oldXml, newXml);
            List<EditOperation> anchoredOps = anchoredEngine().diff(oldXml, newXml);

            // Both should preserve the same events — count keeps to verify
            long plainKeeps = plainOps.stream().filter(op -> op instanceof EditOperation.Keep).count();
            long anchoredKeeps = anchoredOps.stream().filter(op -> op instanceof EditOperation.Keep).count();
            assertTrue(anchoredKeeps >= plainKeeps,
                    "Anchored diff should keep at least as many events. Plain: " + plainKeeps + ", Anchored: " + anchoredKeeps);

            // Both should produce the same total event count when applied
            assertEquals(countOldEvents(plainOps), countOldEvents(anchoredOps),
                    "Old event counts should match");
            assertEquals(countNewEvents(plainOps), countNewEvents(anchoredOps),
                    "New event counts should match");
        }

        @Test
        void anchoredDiffHandlesIdenticalFiles() {
            String xml = "<root><a>1</a><b>2</b><c>3</c></root>";
            List<EditOperation> ops = anchoredEngine().diff(xml, xml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Identical files should produce all Keep: " + ops);
        }

        @Test
        void anchoredDiffHandlesNoAnchors() {
            // All events appear more than once — no unique anchors possible
            String oldXml = "<r><a/><a/><a/></r>";
            String newXml = "<r><a/><a/><a/><a/></r>";
            List<EditOperation> ops = anchoredEngine().diff(oldXml, newXml);
            assertFalse(ops.isEmpty(), "Should still produce a diff result");
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.Insert),
                    "Should detect the inserted element");
        }

        @Test
        void anchoredDiffHandlesCompletelyDifferentFiles() {
            String oldXml = "<old><x>1</x></old>";
            String newXml = "<new><y>2</y></new>";
            List<EditOperation> ops = anchoredEngine().diff(oldXml, newXml);
            assertFalse(ops.isEmpty());
        }

        @Test
        void idAttributeAnchorsRepetitiveStructure() {
            // Repetitive elements — only the id attribute makes them unique
            String oldXml = """
                    <list>
                        <item id="a"><name>Alpha</name></item>
                        <item id="b"><name>Beta</name></item>
                        <item id="c"><name>Charlie</name></item>
                    </list>
                    """;
            String newXml = """
                    <list>
                        <item id="a"><name>Alpha</name></item>
                        <item id="b"><name>Beta Updated</name></item>
                        <item id="c"><name>Charlie</name></item>
                    </list>
                    """;

            List<EditOperation> ops = anchoredEngine().diff(oldXml, newXml);
            // With id-based anchoring, item id="a" and id="c" anchor perfectly,
            // the change should be isolated to item id="b"'s text
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.EditValue),
                    "Should detect text change in item b: " + ops);
            long keeps = ops.stream().filter(op -> op instanceof EditOperation.Keep).count();
            // Most events should be kept (all of item a, item c, list, etc.)
            assertTrue(keeps >= 10, "Most events should be kept, got: " + keeps);
        }

        @Test
        void customAnchorAttributeWorks() {
            DiffConfig config = DiffConfig.builder()
                    .clearAnchorAttributes()
                    .anchorAttribute("data-key")
                    .build();
            EventDiffEngine engine = new EventDiffEngine(config);

            String oldXml = """
                    <list>
                        <item data-key="x"><v>1</v></item>
                        <item data-key="y"><v>2</v></item>
                        <item data-key="z"><v>3</v></item>
                    </list>
                    """;
            String newXml = """
                    <list>
                        <item data-key="x"><v>1</v></item>
                        <item data-key="y"><v>CHANGED</v></item>
                        <item data-key="z"><v>3</v></item>
                    </list>
                    """;

            List<EditOperation> ops = engine.diff(oldXml, newXml);
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.EditValue),
                    "Should detect the value change: " + ops);
            long keeps = ops.stream().filter(op -> op instanceof EditOperation.Keep).count();
            assertTrue(keeps >= 10, "Anchoring by data-key should keep most events, got: " + keeps);
        }

        @Test
        void noAnchorsDisablesAnchoring() {
            DiffConfig config = DiffConfig.builder().noAnchors().build();
            assertFalse(config.useAnchors(), "useAnchors() should be false");
            assertTrue(config.anchorAttributes().isEmpty(), "anchorAttributes should be empty");

            EventDiffEngine engine = new EventDiffEngine(config);
            String xml = "<root id=\"1\"><a>1</a></root>";
            List<EditOperation> ops = engine.diff(xml, xml);
            assertTrue(ops.stream().allMatch(op -> op instanceof EditOperation.Keep),
                    "Identical files should produce all Keep even without anchors: " + ops);
        }

        @Test
        void defaultConfigIncludesIdAndXmlId() {
            DiffConfig config = DiffConfig.defaults();
            assertTrue(config.useAnchors(), "Defaults should enable anchoring");
            assertTrue(config.isAnchorAttribute("id"), "Defaults should include 'id'");
            assertTrue(config.isAnchorAttribute("{http://www.w3.org/XML/1998/namespace}id"),
                    "Defaults should include 'xml:id'");
        }

        @Test
        void anchoredDiffPerformanceOnLargeInput() {
            // Build a large XML with 2000 unique elements with id attributes
            StringBuilder oldSb = new StringBuilder("<root>");
            StringBuilder newSb = new StringBuilder("<root>");
            for (int i = 0; i < 2000; i++) {
                oldSb.append("<item id=\"").append(i).append("\">value").append(i).append("</item>");
                newSb.append("<item id=\"").append(i).append("\">value").append(i).append("</item>");
            }
            // Change one element in the middle
            int changeIdx = 1000;
            oldSb.append("</root>");
            newSb.append("</root>");
            String oldXml = oldSb.toString();
            String newXml = newSb.toString().replace(
                    "<item id=\"" + changeIdx + "\">value" + changeIdx + "</item>",
                    "<item id=\"" + changeIdx + "\">CHANGED</item>");

            long start = System.nanoTime();
            List<EditOperation> ops = anchoredEngine().diff(oldXml, newXml);
            long elapsed = System.nanoTime() - start;

            // With anchors, this should complete in well under 5 seconds
            assertTrue(elapsed < 5_000_000_000L,
                    "Anchored diff should be fast on large input. Took: " + (elapsed / 1_000_000) + "ms");
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.EditValue),
                    "Should detect the changed value");
            // Most events should be Keep
            long keeps = ops.stream().filter(op -> op instanceof EditOperation.Keep).count();
            assertTrue(keeps > 3000, "Most events should be kept, got: " + keeps);
        }

        @Test
        void eventEqualityFallbackStillWorks() {
            // No id attributes, but unique element names serve as fallback anchors
            String oldXml = "<root><unique-header/><a>old</a><unique-footer/></root>";
            String newXml = "<root><unique-header/><a>new</a><unique-footer/></root>";

            List<EditOperation> ops = anchoredEngine().diff(oldXml, newXml);
            assertTrue(ops.stream().anyMatch(op -> op instanceof EditOperation.EditValue),
                    "Should detect the text change: " + ops);
            // unique-header and unique-footer should anchor
            long keeps = ops.stream().filter(op -> op instanceof EditOperation.Keep).count();
            assertTrue(keeps >= 4, "Unique elements should anchor, got keeps: " + keeps);
        }

        private long countOldEvents(List<EditOperation> ops) {
            return ops.stream().filter(op ->
                    op instanceof EditOperation.Keep
                            || op instanceof EditOperation.Remove
                            || op instanceof EditOperation.Rename
                            || op instanceof EditOperation.EditValue
            ).count();
        }

        private long countNewEvents(List<EditOperation> ops) {
            return ops.stream().filter(op ->
                    op instanceof EditOperation.Keep
                            || op instanceof EditOperation.Insert
                            || op instanceof EditOperation.Rename
                            || op instanceof EditOperation.EditValue
            ).count();
        }
    }
}
