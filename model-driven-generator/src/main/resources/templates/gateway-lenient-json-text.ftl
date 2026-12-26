package ${dtoPackage};

/**
 * Reads a text field leniently: a JSON string is its text, and anything else that comes (an object,
 * a list) is kept as its JSON text — the way modux carries what has no class of its own — instead of
 * failing the whole message.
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
