package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * What a use case must do in one concrete case, in plain words: «With the name Ana, it answers
 * ¡Hola, Ana!». It becomes a pending test in the developer-owned module, red until somebody — a
 * person or {@code mvn modux:ai-complete} — writes it.
 */
public record UseCaseScenarioEntity(String id, String name, String text) {
}
