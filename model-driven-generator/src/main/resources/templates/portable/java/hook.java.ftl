package app;

/** Developer-owned hook. Return a response to complete the operation. Null means HTTP 501. */
public final class ${op.name}Hook {
    private ${op.name}Hook() {}

    public static App.${op.name}Response handle(App.${op.name}Request request) {
        return null;
    }
}
