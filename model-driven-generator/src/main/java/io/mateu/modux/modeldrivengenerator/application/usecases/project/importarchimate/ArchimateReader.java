package io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads an ArchiMate model in either of the two formats teams have: Archi's own {@code .archimate}
 * file, or The Open Group's Model Exchange File Format (what most EA tools export). Only the model
 * — elements, relationships and their properties — is read; diagrams are not.
 */
public final class ArchimateReader {

    /** An element: its ArchiMate concept in Archi's spelling (ApplicationComponent, Node…). */
    public record AmElement(String id, String concept, String name, String documentation, Map<String, String> properties) {}

    /** A relationship: its type without the suffix (Serving, Flow, Triggering…). */
    public record AmRelation(String id, String type, String sourceId, String targetId, String name) {}

    public record AmModel(String name, List<AmElement> elements, List<AmRelation> relations) {}

    private ArchimateReader() {
    }

    public static AmModel read(File file) throws Exception {
        try (var in = new java.io.FileInputStream(file)) {
            return read(in);
        }
    }

    public static AmModel read(InputStream in) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        // a model file is data: no DTDs, no external entities
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Document doc = factory.newDocumentBuilder().parse(in);
        var root = doc.getDocumentElement();
        return "model".equals(root.getLocalName()) && root.getNamespaceURI() != null
                && root.getNamespaceURI().startsWith("http://www.opengroup.org/xsd/archimate")
                ? exchange(root) : archi(root);
    }

    /** Archi's {@code .archimate}: elements anywhere under folders, relationships are elements too. */
    private static AmModel archi(Element root) {
        var elements = new ArrayList<AmElement>();
        var relations = new ArrayList<AmRelation>();
        for (var el : descendants(root, "element")) {
            var type = stripPrefix(xsiType(el));
            if (type == null || type.equals("ArchimateDiagramModel") || type.equals("SketchModel")
                    || type.equals("CanvasModel")) continue;
            var props = new LinkedHashMap<String, String>();
            for (var p : children(el, "property")) props.put(p.getAttribute("key"), p.getAttribute("value"));
            if (type.endsWith("Relationship")) {
                relations.add(new AmRelation(el.getAttribute("id"), type.substring(0, type.length() - "Relationship".length()),
                        el.getAttribute("source"), el.getAttribute("target"), blankToNull(el.getAttribute("name"))));
            } else {
                var doc = children(el, "documentation").stream().findFirst().map(Node::getTextContent).orElse(null);
                elements.add(new AmElement(el.getAttribute("id"), type, el.getAttribute("name"), doc, props));
            }
        }
        return new AmModel(root.getAttribute("name"), elements, relations);
    }

    /** The Open Group exchange format: names and documentation are child elements, properties by definition. */
    private static AmModel exchange(Element root) {
        var definitions = new HashMap<String, String>();
        for (var def : descendants(root, "propertyDefinition")) {
            definitions.put(def.getAttribute("identifier"), text(def, "name"));
        }
        var elements = new ArrayList<AmElement>();
        for (var el : descendants(root, "element")) {
            if (!(el.getParentNode() instanceof Element parent) || !"elements".equals(parent.getLocalName())) continue;
            elements.add(new AmElement(el.getAttribute("identifier"), stripPrefix(xsiType(el)), text(el, "name"),
                    text(el, "documentation"), properties(el, definitions)));
        }
        var relations = new ArrayList<AmRelation>();
        for (var rel : descendants(root, "relationship")) {
            relations.add(new AmRelation(rel.getAttribute("identifier"), stripPrefix(xsiType(rel)),
                    rel.getAttribute("source"), rel.getAttribute("target"), text(rel, "name")));
        }
        return new AmModel(text(root, "name"), elements, relations);
    }

    private static Map<String, String> properties(Element el, Map<String, String> definitions) {
        var props = new LinkedHashMap<String, String>();
        for (var holder : children(el, "properties")) {
            for (var p : children(holder, "property")) {
                props.put(definitions.getOrDefault(p.getAttribute("propertyDefinitionRef"), p.getAttribute("propertyDefinitionRef")),
                        text(p, "value"));
            }
        }
        return props;
    }

    private static String xsiType(Element el) {
        var t = el.getAttributeNS("http://www.w3.org/2001/XMLSchema-instance", "type");
        return t == null || t.isBlank() ? null : t;
    }

    private static String stripPrefix(String type) {
        if (type == null) return null;
        var i = type.indexOf(':');
        return i < 0 ? type : type.substring(i + 1);
    }

    private static String text(Element el, String child) {
        return children(el, child).stream().findFirst().map(Node::getTextContent).map(String::trim)
                .filter(s -> !s.isEmpty()).orElse(null);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static List<Element> children(Element el, String localName) {
        var out = new ArrayList<Element>();
        for (var n = el.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && localName.equals(e.getLocalName())) out.add(e);
        }
        return out;
    }

    private static List<Element> descendants(Element el, String localName) {
        var out = new ArrayList<Element>();
        var list = el.getElementsByTagNameNS("*", localName);
        for (int i = 0; i < list.getLength(); i++) out.add((Element) list.item(i));
        if (out.isEmpty()) {
            list = el.getElementsByTagName(localName);
            for (int i = 0; i < list.getLength(); i++) out.add((Element) list.item(i));
        }
        return out;
    }
}
