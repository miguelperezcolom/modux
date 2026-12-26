package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** The language whose endings a text search ignores; SIMPLE ignores none. */
public enum SearchLanguage {
    SPANISH, ENGLISH, CATALAN, FRENCH, GERMAN, ITALIAN, PORTUGUESE, DUTCH, SIMPLE;

    /** The language of a locale ({@code es-ES}). */
    public static SearchLanguage of(String locale) {
        return switch (locale == null || locale.length() < 2 ? "" : locale.substring(0, 2).toLowerCase()) {
            case "es" -> SPANISH;
            case "en", "" -> ENGLISH;
            case "ca" -> CATALAN;
            case "fr" -> FRENCH;
            case "de" -> GERMAN;
            case "it" -> ITALIAN;
            case "pt" -> PORTUGUESE;
            case "nl" -> DUTCH;
            default -> SIMPLE;
        };
    }
}
