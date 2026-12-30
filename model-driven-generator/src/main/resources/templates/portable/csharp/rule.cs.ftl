using System.Text.Json;

// Developer-owned. Keep checks pure and deterministic. Return null for unknown rule IDs.
public static class ${op.name}Rules
{
    public static bool? Check(string ruleId, JsonElement candidate)
    {
        return null;
    }
}
