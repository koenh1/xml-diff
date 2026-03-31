package com.wolterskluwer.wkbe.xmldiff.model;

/**
 * Represents a character/substring-level edit operation within a string diff.
 * Used as the nested edit sequence inside {@link EditOperation.EditValue}.
 */
public sealed interface StringEdit {

    /**
     * A substring that is unchanged.
     */
    record Keep(String text) implements StringEdit {}

    /**
     * A substring that was inserted in the new value.
     */
    record Insert(String text) implements StringEdit {}

    /**
     * A substring that was removed from the old value.
     */
    record Remove(String text) implements StringEdit {}
}
