package com.wolterskluwer.wkbe.xmldiff;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Configuration for the XML diff engine.
 * <p>
 * Element/attribute names use Clark notation: {@code "{namespace}localName"}
 * or just {@code "localName"} for elements with no namespace.
 * <p>
 * Use the builder pattern:
 * <pre>
 * DiffConfig config = DiffConfig.builder()
 *     .unorderedElement("{http://example.com}items")
 *     .unorderedElement("list")
 *     .normalizeAllWhitespace()
 *     .anchorAttribute("data-key")
 *     .build();
 * </pre>
 */
public class DiffConfig {

    /**
     * Default anchor attributes: {@code id} and {@code xml:id}.
     */
    public static final Set<String> DEFAULT_ANCHOR_ATTRIBUTES = Set.of(
            "id",
            "{http://www.w3.org/XML/1998/namespace}id"
    );

    private final Set<String> unorderedElements;
    private final boolean normalizeAllWhitespace;
    private final Set<String> normalizeWhitespaceElements;
    private final Set<String> normalizeWhitespaceAttributes;
    private final boolean matchByNameOnly;
    private final Set<String> anchorAttributes;

    private DiffConfig(Builder builder) {
        this.unorderedElements = Collections.unmodifiableSet(new HashSet<>(builder.unorderedElements));
        this.normalizeAllWhitespace = builder.normalizeAllWhitespace;
        this.normalizeWhitespaceElements = Collections.unmodifiableSet(new HashSet<>(builder.normalizeWhitespaceElements));
        this.normalizeWhitespaceAttributes = Collections.unmodifiableSet(new HashSet<>(builder.normalizeWhitespaceAttributes));
        this.matchByNameOnly = builder.matchByNameOnly;
        this.anchorAttributes = Collections.unmodifiableSet(new HashSet<>(builder.anchorAttributes));
    }

    /**
     * Returns a default config with no special handling.
     */
    public static DiffConfig defaults() {
        return new Builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns true if the given element should have its children treated as unordered.
     *
     * @param namespace the element namespace URI (empty string for no namespace)
     * @param localName the element local name
     */
    public boolean isUnordered(String namespace, String localName) {
        return unorderedElements.contains(toClarkName(namespace, localName));
    }

    /**
     * Returns true if whitespace should be normalized for the text content
     * of the given element.
     */
    public boolean shouldNormalizeText(String namespace, String localName) {
        if (normalizeAllWhitespace)
            return true;
        return normalizeWhitespaceElements.contains(toClarkName(namespace, localName));
    }

    /**
     * Returns true if whitespace should be normalized for the value of the
     * given attribute.
     */
    public boolean shouldNormalizeAttribute(String namespace, String localName) {
        if (normalizeAllWhitespace)
            return true;
        return normalizeWhitespaceAttributes.contains(toClarkName(namespace, localName));
    }

    /**
     * Returns true if events should only match when they have the same type
     * AND name. When false (default), events match by type alone.
     */
    public boolean isMatchByNameOnly() {
        return matchByNameOnly;
    }

    /**
     * Returns true if the diff engine should use anchors to divide the
     * problem into smaller sections before running Myers diff.
     */
    public boolean useAnchors() {
        return !anchorAttributes.isEmpty();
    }

    /**
     * Returns the set of attribute names (in Clark notation) whose values
     * are used as anchor identifiers.  A {@code StartElement} followed by
     * an attribute whose name is in this set produces an anchor key of
     * {@code "elementClarkName|attrClarkName=attrValue"}.
     * <p>
     * Empty set means anchoring is disabled.
     */
    public Set<String> anchorAttributes() {
        return anchorAttributes;
    }

    /**
     * Returns true if the given attribute name (Clark notation) is an
     * anchor attribute.
     */
    public boolean isAnchorAttribute(String clarkName) {
        return anchorAttributes.contains(clarkName);
    }

    /**
     * Normalize whitespace: collapse runs of whitespace to single space, trim.
     */
    public static String normalizeWhitespace(String value) {
        return value.strip().replaceAll("\\s+", " ");
    }

    /**
     * Convert namespace + localName to Clark notation: "{ns}local" or "local".
     */
    public static String toClarkName(String namespace, String localName) {
        if (namespace == null || namespace.isEmpty()) {
            return localName;
        }
        return "{" + namespace + "}" + localName;
    }

    public static class Builder {

        private final Set<String> unorderedElements = new HashSet<>();
        private boolean normalizeAllWhitespace = false;
        private boolean matchByNameOnly = false;
        private final Set<String> anchorAttributes = new HashSet<>(DEFAULT_ANCHOR_ATTRIBUTES);
        private final Set<String> normalizeWhitespaceElements = new HashSet<>();
        private final Set<String> normalizeWhitespaceAttributes = new HashSet<>();

        /**
         * Mark an element as having unordered children.
         *
         * @param clarkName element name in Clark notation, e.g.
         *                  "{http://example.com}items" or "list"
         */
        public Builder unorderedElement(String clarkName) {
            unorderedElements.add(clarkName);
            return this;
        }

        /**
         * Enable whitespace normalization for all text and attribute values.
         */
        public Builder normalizeAllWhitespace() {
            this.normalizeAllWhitespace = true;
            return this;
        }

        /**
         * Enable whitespace normalization for text content of the given element.
         *
         * @param clarkName element name in Clark notation
         */
        public Builder normalizeWhitespace(String clarkName) {
            normalizeWhitespaceElements.add(clarkName);
            return this;
        }

        /**
         * Enable whitespace normalization for the value of the given attribute.
         *
         * @param clarkName attribute name in Clark notation
         */
        public Builder normalizeAttributeWhitespace(String clarkName) {
            normalizeWhitespaceAttributes.add(clarkName);
            return this;
        }

        /**
         * Only match events that share the same type AND name. When enabled,
         * differently-named elements of the same type become insert+remove
         * pairs rather than renames.
         */
        public Builder matchByNameOnly() {
            this.matchByNameOnly = true;
            return this;
        }

        /**
         * Add an anchor attribute.  Elements carrying an attribute with this
         * name will be used as alignment anchors when the attribute value is
         * unique in both old and new documents.
         * <p>
         * Use Clark notation for namespaced attributes, e.g.
         * {@code "{http://www.w3.org/XML/1998/namespace}id"} for {@code xml:id}.
         *
         * @param clarkName attribute name in Clark notation
         */
        public Builder anchorAttribute(String clarkName) {
            anchorAttributes.add(clarkName);
            return this;
        }

        /**
         * Remove all anchor attributes.  This effectively disables
         * attribute-based anchoring.  Event-equality anchoring is also
         * disabled — use this when you want a pure Myers diff.
         */
        public Builder clearAnchorAttributes() {
            anchorAttributes.clear();
            return this;
        }

        /**
         * Convenience alias for {@link #clearAnchorAttributes()} — disables
         * all anchoring entirely.
         */
        public Builder noAnchors() {
            return clearAnchorAttributes();
        }

        public DiffConfig build() {
            return new DiffConfig(this);
        }
    }
}
