package ${project.packageName}.${module.slug}.infra.avro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericDatumReader;
import org.apache.avro.generic.GenericDatumWriter;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.io.EncoderFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Events on the wire as Avro, with their schemas in the registry (Apicurio, through its
 * Confluent-compatible API): the Confluent wire format — a 0 byte, the schema's id in 4 bytes, the
 * Avro binary. A schema is registered under {@code <topic>-value} the first time it is used; the
 * registry refuses one that is not compatible with what is there.
 *
 * <p>Reading accepts both: a payload that starts with the 0 byte is Avro (its schema fetched by
 * id), anything else is JSON — so a consumer keeps working while its producer moves to Avro, and
 * events from systems outside (JSON) still arrive.
 */
@Component("${jstr(module.slug?replace("[^A-Za-z0-9]", "", "r"))}EventPayloads")
public class EventPayloads {

    private final String registry;
    private final ObjectMapper mapper;
    /** What the registry asks for, when it asks: a user and a password. */
    private final String authorization;
    private final HttpClient http = HttpClient.newHttpClient();
    private final Map<String, Integer> ids = new ConcurrentHashMap<>();
    private final Map<Integer, Schema> schemas = new ConcurrentHashMap<>();

    public EventPayloads(@Value("${r"${"}modux.events.schema-registry-url:http://localhost:8085/apis/ccompat/v7}") String registry,
                         @Value("${r"${"}modux.events.schema-registry-username:}") String username,
                         @Value("${r"${"}modux.events.schema-registry-password:}") String password,
                         ObjectMapper mapper) {
        this.registry = registry.endsWith("/") ? registry.substring(0, registry.length() - 1) : registry;
        this.mapper = mapper;
        this.authorization = username.isBlank() ? null : "Basic " + java.util.Base64.getEncoder()
                .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** The event as Avro bytes, its schema registered under the topic. */
    public byte[] avro(String topic, String schemaJson, Object event) {
        try {
            var schema = new Schema.Parser().parse(schemaJson);
            var id = ids.computeIfAbsent(topic + "\n" + schemaJson, k -> register(topic + "-value", schemaJson));
            var out = new ByteArrayOutputStream();
            out.write(0);
            out.write(ByteBuffer.allocate(4).putInt(id).array());
            var encoder = EncoderFactory.get().binaryEncoder(out, null);
            new GenericDatumWriter<Object>(schema).write(toAvro(schema, mapper.valueToTree(event)), encoder);
            encoder.flush();
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot write the event as Avro", e);
        }
    }

    /** The payload as JSON text, whether it came as Avro or as JSON. */
    public String json(byte[] payload) {
        if (payload == null) return null;
        if (payload.length > 5 && payload[0] == 0) {
            try {
                var id = ByteBuffer.wrap(payload, 1, 4).getInt();
                var schema = schemas.computeIfAbsent(id, this::fetch);
                var decoder = DecoderFactory.get().binaryDecoder(payload, 5, payload.length - 5, null);
                var record = new GenericDatumReader<GenericRecord>(schema).read(null, decoder);
                return GenericData.get().toString(record);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Cannot read the Avro event", e);
            }
        }
        return new String(payload, StandardCharsets.UTF_8);
    }

    private HttpRequest.Builder request(String path) {
        var request = HttpRequest.newBuilder(URI.create(registry + path));
        return authorization == null ? request : request.header("Authorization", authorization);
    }

    private int register(String subject, String schemaJson) {
        try {
            var body = mapper.writeValueAsString(Map.of("schema", schemaJson));
            var response = http.send(request("/subjects/" + subject + "/versions")
                            .header("Content-Type", "application/vnd.schemaregistry.v1+json")
                            .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("The schema registry refused the schema of " + subject + ": "
                        + response.statusCode() + " " + response.body());
            }
            return mapper.readTree(response.body()).get("id").asInt();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot reach the schema registry at " + registry, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private Schema fetch(int id) {
        try {
            var response = http.send(request("/schemas/ids/" + id).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) throw new IllegalStateException("No schema " + id + " in the registry");
            return new Schema.Parser().parse(mapper.readTree(response.body()).get("schema").asText());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot reach the schema registry at " + registry, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static Object toAvro(Schema schema, JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) return null;
        switch (schema.getType()) {
            case UNION:
                for (var branch : schema.getTypes()) {
                    if (branch.getType() != Schema.Type.NULL) return toAvro(branch, value);
                }
                return null;
            case RECORD:
                var record = new GenericData.Record(schema);
                for (var field : schema.getFields()) record.put(field.name(), toAvro(field.schema(), value.get(field.name())));
                return record;
            case ARRAY:
                var items = new ArrayList<Object>();
                value.forEach(v -> items.add(toAvro(schema.getElementType(), v)));
                return items;
            case INT:
                return value.asInt();
            case LONG:
                return value.asLong();
            case DOUBLE:
                return value.asDouble();
            case BOOLEAN:
                return value.asBoolean();
            default:
                return value.isTextual() ? value.asText() : value.toString();
        }
    }
}
