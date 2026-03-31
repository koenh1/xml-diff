package com.wolterskluwer.wkbe.xmldiff.model;

import java.util.Objects;

/**
 * Represents a single event in the XML event stream.
 * XML documents are serialized into sequences of these events for diffing.
 */
public sealed interface XmlEvent {

    /**
     * Returns the event type.
     */
    EventType type();

    /**
     * Returns true if this event type supports renaming (has a name component).
     */
    default boolean hasName() {
        return this instanceof StartElement
                || this instanceof EndElement
                || this instanceof Attribute
                || this instanceof ProcessingInstruction;
    }

    /**
     * Returns true if this event type has a value component that can be edited.
     */
    default boolean hasValue() {
        return this instanceof Attribute
                || this instanceof ProcessingInstruction
                || this instanceof Comment
                || this instanceof Text;
    }

    /**
     * Returns the value of this event, or null if it has no value.
     */
    default String value() {
        if (this instanceof Attribute a) return a.value;
        if (this instanceof ProcessingInstruction pi) return pi.value;
        if (this instanceof Comment c) return c.value;
        if (this instanceof Text t) return t.value;
        return null;
    }

    /**
     * Returns true if this event has the same type and name as the other event.
     * For events without names (Comment, Text), only the type is compared.
     */
    default boolean sameTypeAndName(XmlEvent other) {
        if (this.type() != other.type()) return false;
        if (this instanceof StartElement a && other instanceof StartElement b) {
            return Objects.equals(a.namespace, b.namespace) && Objects.equals(a.localName, b.localName);
        }
        if (this instanceof EndElement a && other instanceof EndElement b) {
            return Objects.equals(a.namespace, b.namespace) && Objects.equals(a.localName, b.localName);
        }
        if (this instanceof Attribute a && other instanceof Attribute b) {
            return Objects.equals(a.namespace, b.namespace) && Objects.equals(a.localName, b.localName);
        }
        if (this instanceof ProcessingInstruction a && other instanceof ProcessingInstruction b) {
            return Objects.equals(a.name, b.name);
        }
        // Comment and Text: same type is enough
        return true;
    }

    enum EventType {
        START_ELEMENT, END_ELEMENT, ATTRIBUTE, PROCESSING_INSTRUCTION, COMMENT, TEXT
    }

    record StartElement(String namespace, String prefix, String localName) implements XmlEvent {
        public StartElement(String namespace, String localName) {
            this(namespace, "", localName);
        }
        @Override public EventType type() { return EventType.START_ELEMENT; }
        @Override public String toString() {
            return prefix.isEmpty() ? "<" + localName + ">" : "<" + prefix + ":" + localName + ">";
        }
    }

    record EndElement(String namespace, String prefix, String localName) implements XmlEvent {
        public EndElement(String namespace, String localName) {
            this(namespace, "", localName);
        }
        @Override public EventType type() { return EventType.END_ELEMENT; }
        @Override public String toString() {
            return prefix.isEmpty() ? "</" + localName + ">" : "</" + prefix + ":" + localName + ">";
        }
    }

    record Attribute(String namespace, String prefix, String localName, String value) implements XmlEvent {
        public Attribute(String namespace, String localName, String value) {
            this(namespace, "", localName, value);
        }
        @Override public EventType type() { return EventType.ATTRIBUTE; }
        @Override public String toString() {
            String pfx = prefix.isEmpty() ? "" : prefix + ":";
            return "@" + pfx + localName + "=\"" + value + "\"";
        }
    }

    record ProcessingInstruction(String name, String value) implements XmlEvent {
        @Override public EventType type() { return EventType.PROCESSING_INSTRUCTION; }
        @Override public String toString() { return "<?" + name + " " + value + "?>"; }
    }

    record Comment(String value) implements XmlEvent {
        @Override public EventType type() { return EventType.COMMENT; }
        @Override public String toString() { return "<!--" + value + "-->"; }
    }

    record Text(String value) implements XmlEvent {
        @Override public EventType type() { return EventType.TEXT; }
        @Override public String toString() { return "text(\"" + value + "\")"; }
    }
}
