package ${project.packageName}.${module.slug}.infra.in.soap;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The SOAP border of ${javaComment(module.name)} (WSDL at /ws/${javaComment(module.slug)}.wsdl, schema in
 * src/main/resources/soap/${javaComment(module.slug)}.xsd): each operation runs the same use case as its REST
 * endpoint. The request element crosses to the command, and the result to the response element,
 * through their JSON form — the mapping follows the models without hand-written code. Like the
 * use cases' REST endpoints, a service-to-service border: tighten it when the deployment needs it.
 */
@Endpoint
@RequiredArgsConstructor
public class ${module.slug?cap_first}SoapEndpoint {

    static final String NAMESPACE = "${jstr(soap.namespace)}";

    final ObjectMapper mapper;
<#list operations as op>
    final ${project.packageName}.${module.slug}.application.usecases.${op.slug}.${op.className}UseCase ${op.className?uncap_first};
</#list>
<#list operations as op>

    @PayloadRoot(namespace = NAMESPACE, localPart = "${jstr(op.request)}")
    @ResponsePayload
    public Element ${op.className?uncap_first}(@RequestPayload Element request) throws Exception {
        ${project.packageName}.${module.slug}.application.usecases.${op.slug}.${op.className}Command command = mapper
                .readerFor(${project.packageName}.${module.slug}.application.usecases.${op.slug}.${op.className}Command.class)
                .with(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                .readValue(mapper.<com.fasterxml.jackson.databind.JsonNode>valueToTree(read(request)));
<#if op.hasOutput>
        return write("${jstr(op.response)}", mapper.convertValue(${op.className?uncap_first}.handle(command), Map.class));
<#else>
        ${op.className?uncap_first}.handle(command);
        return write("${jstr(op.response)}", Map.of());
</#if>
    }
</#list>

    /** An element's children as a map: repeated names become lists, leaves their text. */
    static Map<String, Object> read(Element element) {
        var values = new LinkedHashMap<String, Object>();
        for (var node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element child)) continue;
            var name = child.getLocalName() != null ? child.getLocalName() : child.getTagName();
            Object value = hasElements(child) ? read(child) : child.getTextContent().trim();
            if ("".equals(value)) continue;
            values.merge(name, value, (a, b) -> {
                @SuppressWarnings("unchecked")
                var list = a instanceof List<?> l ? (List<Object>) l : new ArrayList<>(List.of(a));
                list.add(b);
                return list;
            });
        }
        return values;
    }

    private static boolean hasElements(Element element) {
        for (var node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node.getNodeType() == Node.ELEMENT_NODE) return true;
        }
        return false;
    }

    static Element write(String name, Map<?, ?> values) throws Exception {
        var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().newDocument();
        var root = document.createElementNS(NAMESPACE, "tns:" + name);
        document.appendChild(root);
        fill(document, root, values);
        return root;
    }

    private static void fill(Document document, Element parent, Map<?, ?> values) {
        values.forEach((key, value) -> {
            for (var item : value instanceof List<?> list ? list : java.util.Collections.singletonList(value)) {
                if (item == null) continue;
                var child = document.createElementNS(NAMESPACE, "tns:" + key);
                if (item instanceof Map<?, ?> map) fill(document, child, map);
                else child.setTextContent(String.valueOf(item));
                parent.appendChild(child);
            }
        });
    }
}
