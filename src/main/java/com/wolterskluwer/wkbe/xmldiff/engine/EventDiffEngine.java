package com.wolterskluwer.wkbe.xmldiff.engine;

import com.wolterskluwer.wkbe.xmldiff.DiffConfig;
import com.wolterskluwer.wkbe.xmldiff.event.EventReorderer;
import com.wolterskluwer.wkbe.xmldiff.event.XmlEventSerializer;
import com.wolterskluwer.wkbe.xmldiff.model.EditOperation;
import com.wolterskluwer.wkbe.xmldiff.model.StringEdit;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Computes the shortest edit sequence between two XML documents represented
 * as event sequences.
 * <p>
 * Uses a modified Myers diff where events of the same type can be matched
 * even if their name or value differs — producing Rename or EditValue
 * operations instead of Insert+Remove.
 */
public class EventDiffEngine {

    private final XmlEventSerializer serializer;
    private final StringDiffEngine stringDiff;
    private final DiffConfig config;

    public EventDiffEngine() {
        this(DiffConfig.defaults());
    }

    public EventDiffEngine(DiffConfig config) {
        this(new XmlEventSerializer(true, config), config);
    }

    public EventDiffEngine(XmlEventSerializer serializer) {
        this(serializer, DiffConfig.defaults());
    }

    public EventDiffEngine(XmlEventSerializer serializer, DiffConfig config) {
        this.serializer = serializer;
        this.stringDiff = new StringDiffEngine();
        this.config = config;
    }

    /**
     * Compute the diff between two XML strings.
     */
    public List<EditOperation> diff(String oldXml, String newXml) {
        List<XmlEvent> oldEvents = serializer.serialize(oldXml);
        List<XmlEvent> newEvents = serializer.serialize(newXml);

        // Reorder children of unordered elements
        EventReorderer reorderer = new EventReorderer(config);
        oldEvents = reorderer.reorder(oldEvents);
        newEvents = reorderer.reorder(newEvents);

        return diff(oldEvents, newEvents);
    }

    /**
     * Compute the diff between two event sequences.
     */
    public List<EditOperation> diff(List<XmlEvent> oldEvents, List<XmlEvent> newEvents) {
        if (config.useAnchors()) {
            return anchoredDiff(oldEvents, newEvents);
        }
        return myersDiff(oldEvents, newEvents);
    }

    /**
     * Anchor-based divide-and-conquer diff.  Finds events that appear
     * exactly once in both lists, uses them as fixed alignment points,
     * and recurses on each section between anchors.  When no anchors
     * are found in a section, falls back to Myers diff.
     */
    private List<EditOperation> anchoredDiff(List<XmlEvent> oldEvents, List<XmlEvent> newEvents) {
        List<int[]> anchors = findAnchors(oldEvents, newEvents);

        if (anchors.isEmpty()) {
            return myersDiff(oldEvents, newEvents);
        }

        List<EditOperation> result = new ArrayList<>();
        int oldPos = 0;
        int newPos = 0;

        for (int[] anchor : anchors) {
            int oldIdx = anchor[0];
            int newIdx = anchor[1];

            // Diff the section before this anchor
            List<XmlEvent> oldSection = oldEvents.subList(oldPos, oldIdx);
            List<XmlEvent> newSection = newEvents.subList(newPos, newIdx);
            result.addAll(anchoredDiff(oldSection, newSection));

            // The anchor itself is a Keep
            result.add(new EditOperation.Keep(oldEvents.get(oldIdx)));

            oldPos = oldIdx + 1;
            newPos = newIdx + 1;
        }

        // Diff the tail after the last anchor
        List<XmlEvent> oldTail = oldEvents.subList(oldPos, oldEvents.size());
        List<XmlEvent> newTail = newEvents.subList(newPos, newEvents.size());
        result.addAll(anchoredDiff(oldTail, newTail));

        return result;
    }

    /**
     * Find anchor points using two strategies:
     * <ol>
     *   <li><b>Attribute-based anchors</b>: {@code StartElement} events
     *       followed by an attribute whose name is in
     *       {@link DiffConfig#anchorAttributes()} produce an anchor key of
     *       {@code "elementClarkName|attrClarkName=attrValue"}.  Keys that
     *       appear exactly once in both lists become anchors at the
     *       {@code StartElement} position.</li>
     *   <li><b>Event-equality anchors</b>: events that appear exactly once
     *       in both lists (by full equality) and are not already covered by
     *       attribute-based anchors.</li>
     * </ol>
     * Returns a list of {@code [oldIndex, newIndex]} pairs forming the
     * longest increasing subsequence of new-positions so that anchors
     * respect the relative ordering of both lists.
     */
    private List<int[]> findAnchors(List<XmlEvent> oldEvents, List<XmlEvent> newEvents) {
        Set<String> anchorAttrs = config.anchorAttributes();

        // ── 1. Attribute-based anchors ──────────────────────────────────
        Map<String, int[]> oldAttrAnchors = buildAttrAnchorIndex(oldEvents, anchorAttrs);
        Map<String, int[]> newAttrAnchors = buildAttrAnchorIndex(newEvents, anchorAttrs);

        // Positions already claimed by attribute anchors
        java.util.Set<Integer> oldClaimed = new java.util.HashSet<>();
        java.util.Set<Integer> newClaimed = new java.util.HashSet<>();

        List<int[]> candidates = new ArrayList<>();

        for (Map.Entry<String, int[]> entry : oldAttrAnchors.entrySet()) {
            int[] oInfo = entry.getValue(); // [count, startElementIndex]
            if (oInfo[0] != 1) continue;
            int[] nInfo = newAttrAnchors.get(entry.getKey());
            if (nInfo != null && nInfo[0] == 1) {
                candidates.add(new int[]{oInfo[1], nInfo[1]});
                oldClaimed.add(oInfo[1]);
                newClaimed.add(nInfo[1]);
            }
        }

        // ── 2. Event-equality anchors (fallback) ────────────────────────
        Map<XmlEvent, int[]> oldInfo = new HashMap<>();
        for (int i = 0; i < oldEvents.size(); i++) {
            if (oldClaimed.contains(i)) continue;
            XmlEvent e = oldEvents.get(i);
            int[] info = oldInfo.get(e);
            if (info == null) {
                oldInfo.put(e, new int[]{1, i});
            } else {
                info[0]++;
            }
        }

        Map<XmlEvent, int[]> newInfo = new HashMap<>();
        for (int i = 0; i < newEvents.size(); i++) {
            if (newClaimed.contains(i)) continue;
            XmlEvent e = newEvents.get(i);
            int[] info = newInfo.get(e);
            if (info == null) {
                newInfo.put(e, new int[]{1, i});
            } else {
                info[0]++;
            }
        }

        for (Map.Entry<XmlEvent, int[]> entry : oldInfo.entrySet()) {
            int[] oInfo = entry.getValue();
            if (oInfo[0] != 1) continue;
            int[] nInfo = newInfo.get(entry.getKey());
            if (nInfo != null && nInfo[0] == 1) {
                candidates.add(new int[]{oInfo[1], nInfo[1]});
            }
        }

        // ── 3. Sort by old-position and compute LIS ─────────────────────
        candidates.sort((a, b) -> Integer.compare(a[0], b[0]));

        if (candidates.isEmpty()) {
            return List.of();
        }

        int[] newPositions = new int[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            newPositions[i] = candidates.get(i)[1];
        }

        List<Integer> lisIndices = longestIncreasingSubsequence(newPositions);
        List<int[]> anchors = new ArrayList<>(lisIndices.size());
        for (int idx : lisIndices) {
            anchors.add(candidates.get(idx));
        }
        return anchors;
    }

    /**
     * Build an index of attribute-based anchor keys for a list of events.
     * <p>
     * For each {@code StartElement} at position {@code i}, scans forward
     * for consecutive {@code Attribute} events.  If any attribute's name
     * (Clark notation) is in {@code anchorAttrs}, an anchor key
     * {@code "elementClarkName|attrClarkName=attrValue"} is recorded with
     * its count and position.
     *
     * @return map from anchor key to {@code [count, startElementIndex]}
     */
    private Map<String, int[]> buildAttrAnchorIndex(List<XmlEvent> events, Set<String> anchorAttrs) {
        Map<String, int[]> index = new HashMap<>();
        for (int i = 0; i < events.size(); i++) {
            XmlEvent event = events.get(i);
            if (!(event instanceof XmlEvent.StartElement se)) continue;

            // Scan forward for consecutive Attribute events
            for (int j = i + 1; j < events.size(); j++) {
                XmlEvent next = events.get(j);
                if (!(next instanceof XmlEvent.Attribute attr)) break;

                String attrClark = DiffConfig.toClarkName(attr.namespace(), attr.localName());
                if (!anchorAttrs.contains(attrClark)) continue;

                String elementClark = DiffConfig.toClarkName(se.namespace(), se.localName());
                String key = elementClark + "|" + attrClark + "=" + attr.value();

                int[] info = index.get(key);
                if (info == null) {
                    index.put(key, new int[]{1, i});
                } else {
                    info[0]++;
                }
            }
        }
        return index;
    }

    /**
     * Standard patience-style LIS.  Returns indices into the input array
     * that form the longest strictly increasing subsequence.
     */
    private static List<Integer> longestIncreasingSubsequence(int[] values) {
        int n = values.length;
        if (n == 0) return List.of();

        int[] tails = new int[n];   // tails[i] = smallest tail value for IS of length i+1
        int[] tailIdx = new int[n]; // index in values[] for tails[i]
        int[] prev = new int[n];    // predecessor index for reconstruction
        int length = 0;

        for (int i = 0; i < n; i++) {
            // Binary search for the position
            int lo = 0, hi = length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tails[mid] < values[i]) lo = mid + 1;
                else hi = mid;
            }
            tails[lo] = values[i];
            tailIdx[lo] = i;
            prev[i] = lo > 0 ? tailIdx[lo - 1] : -1;
            if (lo == length) length++;
        }

        // Reconstruct
        List<Integer> result = new ArrayList<>(length);
        int k = tailIdx[length - 1];
        for (int i = length - 1; i >= 0; i--) {
            result.add(k);
            k = prev[k];
        }
        // Reverse to get ascending order
        for (int i = 0, j = result.size() - 1; i < j; i++, j--) {
            int tmp = result.get(i);
            result.set(i, result.get(j));
            result.set(j, tmp);
        }
        return result;
    }

    /**
     * Core Myers diff on event sequences.
     */
    private List<EditOperation> myersDiff(List<XmlEvent> oldEvents, List<XmlEvent> newEvents) {
        int n = oldEvents.size();
        int m = newEvents.size();

        if (n == 0 && m == 0) {
            return List.of();
        }
        if (n == 0) {
            return newEvents.stream()
                    .map(e -> (EditOperation) new EditOperation.Insert(e))
                    .toList();
        }
        if (m == 0) {
            return oldEvents.stream()
                    .map(e -> (EditOperation) new EditOperation.Remove(e))
                    .toList();
        }

        // Myers diff on event sequences
        int max = n + m;
        int[] v = new int[2 * max + 1];
        List<int[]> trace = new ArrayList<>();

        for (int d = 0; d <= max; d++) {
            trace.add(v.clone());
            for (int k = -d; k <= d; k += 2) {
                int x;
                if (k == -d || (k != d && v[k - 1 + max] < v[k + 1 + max])) {
                    x = v[k + 1 + max]; // insert
                } else {
                    x = v[k - 1 + max] + 1; // remove
                }
                int y = x - k;

                // Follow diagonal (matching events of the same type)
                while (x < n && y < m && eventsMatch(oldEvents.get(x), newEvents.get(y))) {
                    x++;
                    y++;
                }

                v[k + max] = x;
                if (x >= n && y >= m) {
                    return buildEditScript(trace, oldEvents, newEvents, d, max);
                }
            }
        }

        throw new IllegalStateException("Diff computation failed");
    }

    /**
     * Two events "match" for Myers diagonal purposes. When
     * {@code matchByNameOnly} is enabled, events must share both type and
     * name. Otherwise, matching by type alone is sufficient.
     */
    private boolean eventsMatch(XmlEvent a, XmlEvent b) {
        if (config.isMatchByNameOnly())
            return a.sameTypeAndName(b);
        return a.type() == b.type();
    }

    private List<EditOperation> buildEditScript(List<int[]> trace,
                                                 List<XmlEvent> oldEvents,
                                                 List<XmlEvent> newEvents,
                                                 int d, int max) {
        List<EditOperation> edits = new ArrayList<>();
        int x = oldEvents.size();
        int y = newEvents.size();

        for (int i = d; i > 0; i--) {
            int[] v = trace.get(i);
            int k = x - y;

            int prevK;
            if (k == -i || (k != i && v[k - 1 + max] < v[k + 1 + max])) {
                prevK = k + 1;
            } else {
                prevK = k - 1;
            }

            int prevX = v[prevK + max];
            int prevY = prevX - prevK;

            // Diagonal moves — same type events
            while (x > prevX && y > prevY) {
                x--;
                y--;
                edits.add(classifyMatch(oldEvents.get(x), newEvents.get(y)));
            }

            if (x == prevX) {
                y--;
                edits.add(new EditOperation.Insert(newEvents.get(y)));
            } else {
                x--;
                edits.add(new EditOperation.Remove(oldEvents.get(x)));
            }
        }

        // Remaining diagonal
        while (x > 0 && y > 0) {
            x--;
            y--;
            edits.add(classifyMatch(oldEvents.get(x), newEvents.get(y)));
        }

        // Reverse
        List<EditOperation> result = new ArrayList<>(edits.size());
        for (int i = edits.size() - 1; i >= 0; i--) {
            result.add(edits.get(i));
        }
        return result;
    }

    /**
     * Classify a matched pair of same-type events into Keep, Rename, or
     * EditValue.
     */
    private EditOperation classifyMatch(XmlEvent oldEvent, XmlEvent newEvent) {
        if (oldEvent.equals(newEvent)) {
            return new EditOperation.Keep(oldEvent);
        }

        boolean sameName = oldEvent.sameTypeAndName(newEvent);
        boolean sameValue = java.util.Objects.equals(oldEvent.value(), newEvent.value());

        if (!sameName && !sameValue) {
            if (oldEvent.hasValue()) {
                List<StringEdit> valueEdits = stringDiff.diff(oldEvent.value(), newEvent.value());
                return new EditOperation.EditValue(oldEvent, newEvent, valueEdits);
            } else {
                return new EditOperation.Rename(oldEvent, newEvent);
            }
        }

        if (!sameName) {
            return new EditOperation.Rename(oldEvent, newEvent);
        }

        // Same name, different value
        List<StringEdit> valueEdits = stringDiff.diff(oldEvent.value(), newEvent.value());
        return new EditOperation.EditValue(oldEvent, newEvent, valueEdits);
    }
}
