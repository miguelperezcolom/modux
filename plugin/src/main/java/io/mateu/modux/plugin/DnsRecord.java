package io.mateu.modux.plugin;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One value of one DNS name. {@code value} is written one way whatever the provider answers (no
 * quotes around a TXT, no final dot), so records can be compared.
 *
 * @param name the whole name, in lower case (mail.acme.com)
 * @param id   the provider's id of it, when it has one
 * @param raw  the value as the provider wrote it; null when it did not come from one
 */
public record DnsRecord(String name, String type, String value, String id, String raw) {

    private static final Pattern QUOTED = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    public static DnsRecord of(String name, String type, String value) {
        return read(name, type, value, null).withoutOrigin();
    }

    static DnsRecord read(String name, String type, String value, String id) {
        var theType = type.trim().toUpperCase(Locale.ROOT);
        return new DnsRecord(host(name), theType, canonical(theType, value), id, value);
    }

    private DnsRecord withoutOrigin() {
        return new DnsRecord(name, type, value, null, null);
    }

    boolean same(DnsRecord other) {
        return name.equals(other.name) && type.equals(other.type) && value.equals(other.value);
    }

    /**
     * What it is there for, when two different answers would contradict each other: where the name
     * points, who gets its mail, its one SPF. Null when any number of them live together (a
     * verification TXT).
     */
    String purpose() {
        return switch (type) {
            // the last ones are the providers' own ways of pointing a name somewhere
            case "A", "AAAA", "CNAME", "ALIAS", "ANAME", "NETLIFY", "NETLIFYV6" -> "address";
            case "MX" -> "mail";
            case "TXT" -> {
                var text = value.toLowerCase(Locale.ROOT);
                yield text.startsWith("v=spf1") ? "spf" : text.startsWith("v=dmarc1") ? "dmarc"
                        : text.startsWith("v=dkim1") ? "dkim" : null;
            }
            default -> null;
        };
    }

    /** Whether both cannot be there at once; a CNAME admits nothing else at its name. */
    boolean clashesWith(DnsRecord other) {
        if (!name.equals(other.name) || same(other)) return false;
        return "CNAME".equals(type) || "CNAME".equals(other.type)
                || purpose() != null && purpose().equals(other.purpose());
    }

    /** The priority of an MX. */
    int priority() {
        return Integer.parseInt(value.substring(0, value.indexOf(' ')));
    }

    /** An MX without its priority; anything else, whole. */
    String target() {
        return "MX".equals(type) ? value.substring(value.indexOf(' ') + 1) : value;
    }

    /** A TXT as zone files write it: in quotes, in pieces of 255 at most. */
    static String quoted(String text) {
        var out = new StringBuilder();
        for (int i = 0; i < Math.max(1, text.length()); i += 250) {
            if (i > 0) out.append(' ');
            out.append('"').append(text.substring(i, Math.min(text.length(), i + 250))
                    .replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        return out.toString();
    }

    static String host(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replaceAll("\\.$", "");
    }

    static String canonical(String type, String value) {
        var text = value == null ? "" : value.trim();
        return switch (type) {
            case "TXT" -> {
                if (!text.startsWith("\"")) yield text;
                var out = new StringBuilder();
                var pieces = QUOTED.matcher(text);
                while (pieces.find()) out.append(pieces.group(1).replaceAll("\\\\(.)", "$1"));
                yield out.toString();
            }
            case "CNAME" -> host(text);
            case "MX" -> {
                var parts = text.split("\\s+", 2);
                if (parts.length < 2 || !parts[0].matches("\\d{1,5}")) {
                    throw new IllegalArgumentException("An MX is a priority and a host (10 mail.acme.com), not '" + value + "'");
                }
                yield Integer.parseInt(parts[0]) + " " + host(parts[1]);
            }
            case "AAAA" -> {
                try {
                    // with a colon it is an address, never a name to look up
                    yield text.contains(":") ? java.net.InetAddress.getByName(text).getHostAddress() : text;
                } catch (java.net.UnknownHostException e) {
                    yield text.toLowerCase(Locale.ROOT);
                }
            }
            default -> text;
        };
    }

    @Override
    public String toString() {
        return name + " " + type + " " + (value.length() > 90 ? value.substring(0, 87) + "…" : value);
    }
}
