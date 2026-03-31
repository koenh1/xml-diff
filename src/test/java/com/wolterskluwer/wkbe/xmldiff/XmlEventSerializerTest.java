package com.wolterskluwer.wkbe.xmldiff;

import com.wolterskluwer.wkbe.xmldiff.event.XmlEventSerializer;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class XmlEventSerializerTest {

    private final XmlEventSerializer serializer = new XmlEventSerializer();

    @Test
    void simpleElement() {
        List<XmlEvent> events = serializer.serialize("<root/>");
        assertEquals(List.of(
                new XmlEvent.StartElement("", "root"),
                new XmlEvent.EndElement("", "root")
        ), events);
    }

    @Test
    void elementWithText() {
        List<XmlEvent> events = serializer.serialize("<root>hello</root>");
        assertEquals(List.of(
                new XmlEvent.StartElement("", "root"),
                new XmlEvent.Text("hello"),
                new XmlEvent.EndElement("", "root")
        ), events);
    }

    @Test
    void attributesSortedByName() {
        List<XmlEvent> events = serializer.serialize("<root zebra=\"z\" alpha=\"a\" mid=\"m\"/>");
        assertEquals(List.of(
                new XmlEvent.StartElement("", "root"),
                new XmlEvent.Attribute("", "alpha", "a"),
                new XmlEvent.Attribute("", "mid", "m"),
                new XmlEvent.Attribute("", "zebra", "z"),
                new XmlEvent.EndElement("", "root")
        ), events);
    }

    @Test
    void nestedElements() {
        String xml = "<root><child><grandchild/></child></root>";
        List<XmlEvent> events = serializer.serialize(xml);
        assertEquals(List.of(
                new XmlEvent.StartElement("", "root"),
                new XmlEvent.StartElement("", "child"),
                new XmlEvent.StartElement("", "grandchild"),
                new XmlEvent.EndElement("", "grandchild"),
                new XmlEvent.EndElement("", "child"),
                new XmlEvent.EndElement("", "root")
        ), events);
    }

    @Test
    void whitespaceOnlyTextIgnored() {
        String xml = "<root>  \n  <child/>\n</root>";
        List<XmlEvent> events = serializer.serialize(xml);
        assertEquals(List.of(
                new XmlEvent.StartElement("", "root"),
                new XmlEvent.StartElement("", "child"),
                new XmlEvent.EndElement("", "child"),
                new XmlEvent.EndElement("", "root")
        ), events);
    }

    @Test
    void whitespaceOnlyTextPreservedWhenConfigured() {
        XmlEventSerializer preserving = new XmlEventSerializer(false);
        String xml = "<root> <child/> </root>";
        List<XmlEvent> events = preserving.serialize(xml);
        assertTrue(events.stream().anyMatch(e -> e instanceof XmlEvent.Text));
    }

    @Test
    void processingInstruction() {
        String xml = "<?xml version=\"1.0\"?><root><?target data?></root>";
        List<XmlEvent> events = serializer.serialize(xml);
        assertTrue(events.stream().anyMatch(e ->
                e instanceof XmlEvent.ProcessingInstruction pi
                && pi.name().equals("target")
                && pi.value().equals("data")));
    }

    @Test
    void namespacedElements() {
        String xml = "<root xmlns:ns=\"http://example.com\"><ns:child ns:attr=\"val\"/></root>";
        List<XmlEvent> events = serializer.serialize(xml);
        assertTrue(events.stream().anyMatch(e ->
                e instanceof XmlEvent.StartElement se
                && se.namespace().equals("http://example.com")
                && se.localName().equals("child")));
        assertTrue(events.stream().anyMatch(e ->
                e instanceof XmlEvent.Attribute a
                && a.namespace().equals("http://example.com")
                && a.localName().equals("attr")
                && a.value().equals("val")));
    }

    @Test
    void multipleAttributes() {
        String xml = "<root><item a=\"1\" b=\"2\" c=\"3\"/></root>";
        List<XmlEvent> events = serializer.serialize(xml);

        // Find attribute events - should be sorted
        List<XmlEvent.Attribute> attrs = events.stream()
                .filter(e -> e instanceof XmlEvent.Attribute)
                .map(e -> (XmlEvent.Attribute) e)
                .toList();

        assertEquals(3, attrs.size());
        assertEquals("a", attrs.get(0).localName());
        assertEquals("b", attrs.get(1).localName());
        assertEquals("c", attrs.get(2).localName());
    }
}
