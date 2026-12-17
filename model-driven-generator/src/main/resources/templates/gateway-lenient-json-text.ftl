package ${dtoPackage};

/**
 * Reads a text field of an external API leniently: a JSON string is its text, and anything else
 * the API sends where its spec gave no type (an object, an array) is kept as its JSON text — the
 * way modux carries values it does not model — instead of failing the whole answer.
 */
public class LenientJsonText extends tools.jackson.databind.ValueDeserializer<String> {

    @Override
    public String deserialize(tools.jackson.core.JsonParser parser, tools.jackson.databind.DeserializationContext context) {
        if (parser.currentToken().isScalarValue()) {
            return parser.getValueAsString();
        }
        return context.readTree(parser).toString();
    }
}
