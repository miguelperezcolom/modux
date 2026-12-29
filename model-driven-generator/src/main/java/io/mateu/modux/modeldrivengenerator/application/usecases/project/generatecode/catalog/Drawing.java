package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A Mermaid flowchart whose nodes are named by their keys. */
public final class Drawing {
    private final StringBuilder head;
    private final Map<String, String> ids = new TreeMap<>();
    private final List<String> lines = new ArrayList<>();
    private String indent = "    ";

    public Drawing(String direction) {
        head = new StringBuilder("```mermaid\nflowchart ").append(direction).append('\n');
    }

    public boolean has(String key) {
        return ids.containsKey(key);
    }

    public void box(String key, String shape, String label, String style) {
        if (ids.putIfAbsent(key, "n" + ids.size()) != null) return;
        head.append(indent).append(ids.get(key)).append(shape.replace("%s", String.join("<br/>", java.util.Arrays.stream(label.split("<br/>")).map(Drawing::text).toList())))
                .append(":::").append(style).append('\n');
    }

    public void open(String key, String title) {
        head.append(indent).append("subgraph ").append(key).append("[\"").append(text(title)).append("\"]\n");
        indent += "    ";
    }

    public void close() {
        indent = indent.substring(4);
        head.append(indent).append("end\n");
    }

    public void line(String from, String to, String label, boolean dotted) {
        var line = ids.get(from) + (dotted ? " -.->" : " -->") + (label.isBlank() ? " " : "|\"" + text(label) + "\"| ") + ids.get(to);
        if (!lines.contains(line)) lines.add(line);
    }

    /** What a person wrote is text, whatever it looks like. */
    private static String text(String s) {
        return s.replace("#", "#35;").replace("&", "#38;").replace("\"", "#quot;").replace("<", "#lt;").replace(">", "#gt;").replace("`", "#96;").replaceAll("\\s+", " ");
    }

    @Override
    public String toString() {
        lines.forEach(l -> head.append("    ").append(l).append('\n'));
        return head + """
                    classDef person fill:#e3f2fd,stroke:#1565c0,color:#000
                    classDef container fill:#ffffff,stroke:#424242,color:#000
                    classDef store fill:#f1f8e9,stroke:#558b2f,color:#000
                    classDef external fill:#eeeeee,stroke:#757575,color:#000
                ```
                """;
    }
}
