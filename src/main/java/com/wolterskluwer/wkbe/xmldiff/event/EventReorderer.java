package com.wolterskluwer.wkbe.xmldiff.event;

import com.wolterskluwer.wkbe.xmldiff.DiffConfig;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reorders child element groups within elements configured as unordered.
 * <p>
 * For each element in the {@link DiffConfig#isUnordered(String, String)}
 * set, the direct child element groups (each spanning from
 * {@code StartElement} to matching {@code EndElement}) are sorted by a
 * deterministic text signature. Non-element children (text, comments, PIs,
 * attributes) between child elements are left in place relative to the
 * sorted children.
 */
public class EventReorderer {

    private final DiffConfig config;

    public EventReorderer(DiffConfig config) {
        this.config = config;
    }

    /**
     * Reorder the event list so that children of unordered elements are
     * sorted deterministically.
     */
    public List<XmlEvent> reorder(List<XmlEvent> events) {
        List<XmlEvent> result = new ArrayList<>(events.size());
        int i = 0;

        while (i < events.size()) {
            XmlEvent event = events.get(i);

            if (event instanceof XmlEvent.StartElement se
                    && config.isUnordered(se.namespace(), se.localName())) {
                // Emit the StartElement itself
                result.add(event);
                i++;

                // Collect child slices until matching EndElement
                List<List<XmlEvent>> childSlices = new ArrayList<>();
                List<XmlEvent> interstitial = new ArrayList<>(); // non-element events before first child or between children
                int depth = 1;

                while (i < events.size() && depth > 0) {
                    XmlEvent current = events.get(i);

                    if (current instanceof XmlEvent.EndElement && depth == 1) {
                        // This is the closing tag of our unordered parent
                        // Flush any trailing interstitial events
                        if (!interstitial.isEmpty()) {
                            // Attach trailing non-element events to previous slice or emit directly
                            if (!childSlices.isEmpty()) {
                                childSlices.get(childSlices.size() - 1).addAll(interstitial);
                            } else {
                                // No child elements at all, just non-element content
                                result.addAll(interstitial);
                            }
                            interstitial = new ArrayList<>();
                        }

                        // Sort the child slices by signature
                        childSlices.sort(Comparator.comparing(this::sliceSignature));
                        for (List<XmlEvent> slice : childSlices) {
                            result.addAll(slice);
                        }

                        // Emit the EndElement
                        result.add(current);
                        depth = 0;
                    } else if (current instanceof XmlEvent.StartElement && depth == 1) {
                        // Start of a direct child element — collect its full slice
                        if (!interstitial.isEmpty()) {
                            // Prepend interstitial to this child's slice
                            List<XmlEvent> slice = new ArrayList<>(interstitial);
                            interstitial = new ArrayList<>();
                            int childDepth = 1;
                            slice.add(current);
                            i++;
                            while (i < events.size() && childDepth > 0) {
                                XmlEvent inner = events.get(i);
                                slice.add(inner);
                                if (inner instanceof XmlEvent.StartElement)
                                    childDepth++;
                                else if (inner instanceof XmlEvent.EndElement)
                                    childDepth--;
                                i++;
                            }
                            childSlices.add(slice);
                            continue; // i already advanced
                        } else {
                            List<XmlEvent> slice = new ArrayList<>();
                            int childDepth = 1;
                            slice.add(current);
                            i++;
                            while (i < events.size() && childDepth > 0) {
                                XmlEvent inner = events.get(i);
                                slice.add(inner);
                                if (inner instanceof XmlEvent.StartElement)
                                    childDepth++;
                                else if (inner instanceof XmlEvent.EndElement)
                                    childDepth--;
                                i++;
                            }
                            childSlices.add(slice);
                            continue; // i already advanced
                        }
                    } else {
                        // Non-element event at depth 1 (text, comment, PI, attribute)
                        if (depth == 1) {
                            interstitial.add(current);
                        } else {
                            // Shouldn't reach here since we handle nested elements above
                            result.add(current);
                        }
                    }
                    i++;
                }
            } else {
                result.add(event);
                i++;
            }
        }

        return result;
    }

    /**
     * Compute a deterministic signature for a child element slice, used for
     * sorting. The signature is the concatenation of all events' toString().
     */
    private String sliceSignature(List<XmlEvent> slice) {
        StringBuilder sb = new StringBuilder();
        for (XmlEvent event : slice) {
            sb.append(event.toString());
        }
        return sb.toString();
    }
}
