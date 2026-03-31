package com.wolterskluwer.wkbe.xmldiff.model;

import java.util.List;

/**
 * Represents a single edit operation in the XML diff edit sequence.
 */
public sealed interface EditOperation {

    /**
     * An event that is unchanged between old and new.
     */
    record Keep(XmlEvent event) implements EditOperation {}

    /**
     * An event that was inserted in the new document.
     */
    record Insert(XmlEvent event) implements EditOperation {}

    /**
     * An event that was removed from the old document.
     */
    record Remove(XmlEvent event) implements EditOperation {}

    /**
     * An event whose name was changed (same type, different name).
     * Applicable to StartElement, EndElement, Attribute, ProcessingInstruction.
     */
    record Rename(XmlEvent oldEvent, XmlEvent newEvent) implements EditOperation {}

    /**
     * An event whose value was edited, with a nested string-level edit sequence.
     * Applicable to Attribute, ProcessingInstruction, Comment, Text.
     */
    record EditValue(XmlEvent oldEvent, XmlEvent newEvent,
                     List<StringEdit> valueEdits) implements EditOperation {}
}
