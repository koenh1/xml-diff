package com.wolterskluwer.wkbe.xmldiff.event;

import com.wolterskluwer.wkbe.xmldiff.DiffConfig;
import com.wolterskluwer.wkbe.xmldiff.model.XmlEvent;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.DefaultHandler2;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Serializes an XML document into a flat list of {@link XmlEvent}s.
 * Attributes within each element are sorted by (namespace, localName).
 */
public class XmlEventSerializer {

    private final boolean ignoreWhitespaceOnlyText;
    private final DiffConfig config;

    public XmlEventSerializer() {
        this(true, DiffConfig.defaults());
    }

    public XmlEventSerializer(boolean ignoreWhitespaceOnlyText) {
        this(ignoreWhitespaceOnlyText, DiffConfig.defaults());
    }

    public XmlEventSerializer(boolean ignoreWhitespaceOnlyText, DiffConfig config) {
        this.ignoreWhitespaceOnlyText = ignoreWhitespaceOnlyText;
        this.config = config;
    }

    /**
     * Serialize an XML string into a list of events.
     */
    public List<XmlEvent> serialize(String xml) {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://xml.org/sax/features/namespace-prefixes", true);
            SAXParser parser = factory.newSAXParser();

            EventHandler handler = new EventHandler();
            XMLReader xmlReader = parser.getXMLReader();
            xmlReader.setContentHandler(handler);
            xmlReader.setProperty("http://xml.org/sax/properties/lexical-handler", handler);
            xmlReader.parse(new InputSource(new StringReader(xml)));
            return handler.events;
        } catch (Exception e) {
            throw new XmlSerializationException("Failed to serialize XML to events", e);
        }
    }

    private class EventHandler extends DefaultHandler2 {
        final List<XmlEvent> events = new ArrayList<>();
        private final StringBuilder textBuffer = new StringBuilder();
        private final Deque<String[]> elementStack = new ArrayDeque<>(); // [namespace, localName]

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            flushText();
            String ns = uri != null ? uri : "";
            String prefix = extractPrefix(qName, localName);
            events.add(new XmlEvent.StartElement(ns, prefix, localName));
            elementStack.push(new String[]{ns, localName});

            // Collect and sort attributes by (namespace, localName)
            List<XmlEvent.Attribute> attrs = new ArrayList<>();
            for (int i = 0; i < attributes.getLength(); i++) {
                String attrUri = attributes.getURI(i);
                String attrLocal = attributes.getLocalName(i);
                String attrQName = attributes.getQName(i);
                String attrValue = attributes.getValue(i);

                // Skip xmlns declarations
                if (attrQName.equals("xmlns") || attrQName.startsWith("xmlns:")) {
                    continue;
                }

                String attrNs = attrUri != null ? attrUri : "";
                String attrPrefix = extractPrefix(attrQName, attrLocal);

                // Apply whitespace normalization to attribute values if configured
                if (config.shouldNormalizeAttribute(attrNs, attrLocal)) {
                    attrValue = DiffConfig.normalizeWhitespace(attrValue);
                }

                attrs.add(new XmlEvent.Attribute(attrNs, attrPrefix, attrLocal, attrValue));
            }
            attrs.sort(Comparator.comparing(XmlEvent.Attribute::namespace)
                    .thenComparing(XmlEvent.Attribute::localName));
            events.addAll(attrs);
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            flushText();
            String ns = uri != null ? uri : "";
            String prefix = extractPrefix(qName, localName);
            events.add(new XmlEvent.EndElement(ns, prefix, localName));
            if (!elementStack.isEmpty()) {
                elementStack.pop();
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            textBuffer.append(ch, start, length);
        }

        @Override
        public void processingInstruction(String target, String data) {
            flushText();
            events.add(new XmlEvent.ProcessingInstruction(target, data != null ? data : ""));
        }

        @Override
        public void comment(char[] ch, int start, int length) {
            flushText();
            events.add(new XmlEvent.Comment(new String(ch, start, length)));
        }

        private void flushText() {
            if (textBuffer.length() > 0) {
                String text = textBuffer.toString();
                textBuffer.setLength(0);
                if (ignoreWhitespaceOnlyText && text.isBlank()) {
                    return;
                }

                // Apply whitespace normalization if configured for the current element
                if (!elementStack.isEmpty()) {
                    String[] current = elementStack.peek();
                    if (config.shouldNormalizeText(current[0], current[1])) {
                        text = DiffConfig.normalizeWhitespace(text);
                    }
                }

                events.add(new XmlEvent.Text(text));
            }
        }

        @Override
        public void endDocument() {
            flushText();
        }

        private String extractPrefix(String qName, String localName) {
            if (qName != null && qName.contains(":")) {
                return qName.substring(0, qName.indexOf(':'));
            }
            return "";
        }
    }

    public static class XmlSerializationException extends RuntimeException {
        public XmlSerializationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
