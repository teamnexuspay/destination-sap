package com.nexuspay.destsap.iso20022;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** Keeps the Swagger contract honest: it parses, covers the flows, and every XML sample passes its Nexus XSD. */
class OpenApiContractTest {

    private static final XsdValidator VALIDATOR = XsdValidator.load();

    private record XmlExample(String where, String direction, String value) {}

    @SuppressWarnings("unchecked")
    private static Map<String, Object> contract() throws IOException {
        try (InputStream in = OpenApiContractTest.class.getResourceAsStream("/static/openapi.yaml")) {
            return new Yaml().load(in);
        }
    }

    /** Collects every application/xml example under a node; each says which Nexus XSD it follows in x-xsd. */
    @SuppressWarnings("unchecked")
    private static void xmlExamples(Object node, String where, List<XmlExample> out) {
        if (node instanceof Map<?, ?> map) {
            if (map.get("application/xml") instanceof Map<?, ?> media && media.get("examples") instanceof Map<?, ?> examples) {
                examples.forEach((name, ex) -> {
                    Map<String, Object> e = (Map<String, Object>) ex;
                    out.add(new XmlExample(where + " " + name, (String) e.get("x-xsd"), (String) e.get("value")));
                });
            }
            map.forEach((k, v) -> xmlExamples(v, where + "/" + k, out));
        } else if (node instanceof List<?> list) {
            list.forEach(v -> xmlExamples(v, where, out));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void contractParsesAndCoversTheFlows() throws IOException {
        Map<String, Object> doc = contract();
        assertEquals("3.1.0", doc.get("openapi"));
        Map<String, Object> paths = (Map<String, Object>) doc.get("paths");
        for (String p : List.of("/iso20022/pacs008", "/iso20022/pacs002", "/v1/fxp-accounts", "/v1/fxp-accounts/{account}", "/v1/connectivity/heartbeat")) {
            assertTrue(paths.containsKey(p), p);
        }
        Map<String, Object> params = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("parameters");
        assertEquals("X-Demo-Mode", ((Map<String, Object>) params.get("DemoMode")).get("name"));
        assertEquals("X-Test-Mode", ((Map<String, Object>) params.get("TestMode")).get("name"));
    }

    @Test
    void everyXmlSampleIsValidAgainstItsXsd() throws IOException {
        List<XmlExample> examples = new ArrayList<>();
        xmlExamples(contract(), "", examples);
        assertTrue(examples.size() >= 4, "examples found: " + examples.size());
        for (XmlExample ex : examples) {
            Direction d = Direction.valueOf(ex.direction().toUpperCase());
            ValidationResult r = VALIDATOR.validate(ex.value().getBytes(StandardCharsets.UTF_8), d);
            assertTrue(r.valid(), ex.where() + " " + r.errors());
        }
    }

    @Test
    void everyAnswerIsDocumented() throws IOException {
        List<XmlExample> examples = new ArrayList<>();
        xmlExamples(contract(), "", examples);
        assertTrue(examples.stream().anyMatch(e -> e.where().contains("/iso20022/pacs008") && e.where().contains("200")
                && "inbound".equals(e.direction())), "pacs.002 answers");
    }
}
