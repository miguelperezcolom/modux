package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.tools.ToolProvider;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class LocalSagaExecutionTest {
    private static final Path CHECKOUT = Path.of("../sample/patterns/saga/model-driven-store.yaml");
    static {
        System.setProperty("modux.model-file", CHECKOUT.toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired CommonFileRepository store;

    @Test
    void executeGeneratedCheckout(@TempDir Path temp) throws Exception {
        var model = Files.copy(CHECKOUT, temp.resolve("checkout.yaml"));
        store.loadFrom(model.toString());
        generator.handle(new GenerateCodeCommand("checkout", temp.toString(), null, false));
        var args = new ArrayList<String>();
        args.add("-d");
        args.add(temp.toString());
        try (var files = Files.walk(temp)) {
            files.filter(p -> p.endsWith("CheckoutSagaSaga.java") || p.endsWith("CheckoutSagaSteps.java"))
                    .forEach(p -> args.add(p.toString()));
        }
        assertThat(args).hasSize(4);
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new))).isZero();
        try (var loader = new URLClassLoader(new URL[]{temp.toUri().toURL()}, getClass().getClassLoader())) {
            var source = Files.readString(Path.of(args.get(2)));
            var prefix = source.substring(source.indexOf("package ") + 8, source.indexOf(';')) + ".CheckoutSaga";
            var saga = loader.loadClass(prefix + "Saga");
            var port = loader.loadClass(prefix + "Steps");
            check(saga, port, null, false, "reservarInventario", "cobrar", "confirmarPedido");
            check(saga, port, "reservarInventario", false, "reservarInventario");
            check(saga, port, "cobrar", false, "reservarInventario", "cobrar", "cancelarInventario");
            for (boolean failRefund : new boolean[]{false, true}) {
                check(saga, port, "confirmarPedido", failRefund,
                        "reservarInventario", "cobrar", "confirmarPedido", "reembolsar", "cancelarInventario");
            }
        }
    }

    private void check(Class<?> saga, Class<?> port, String failAt, boolean failRefund, String... expected) throws Exception {
        for (var failure : new Exception[]{new IllegalStateException("forward"), new java.io.IOException("forward, checked")}) {
            check(saga, port, failAt, failRefund, failure, expected);
        }
    }

    private void check(Class<?> saga, Class<?> port, String failAt, boolean failRefund, Exception failure, String... expected) throws Exception {
        var trace = new ArrayList<String>();
        var refund = new IllegalStateException("refund");
        // not a java.lang.reflect.Proxy: it would wrap a checked exception, and a hook with @SneakyThrows does not
        var steps = org.mockito.Mockito.mock(port, call -> {
            var method = call.getMethod();
            assertThat(call.getArguments()).containsExactly("event");
            trace.add(method.getName());
            if (method.getName().equals(failAt)) throw failure;
            if (failRefund && method.getName().equals("reembolsar")) throw refund;
            return null;
        });
        var instance = saga.getConstructor(port).newInstance(steps);
        var execute = saga.getMethod("execute", String.class);
        if (failAt == null) execute.invoke(instance, "event");
        else {
            assertThatThrownBy(() -> execute.invoke(instance, "event"))
                    .isInstanceOf(InvocationTargetException.class).hasCause(failure);
            if (failRefund) assertThat(failure.getSuppressed()).containsExactly(refund);
            else assertThat(failure.getSuppressed()).isEmpty();
        }
        assertThat(trace).containsExactly(expected);
    }

    @Test
    void rejectMissingAndRecursiveCompensation(@TempDir Path temp) throws Exception {
        var shared = Files.writeString(temp.resolve("shared.yaml"), Files.readString(CHECKOUT)
                .replace("compensatingStepId: \"cancelar-inventario\"", "compensatingStepId: \"reembolsar\""));
        store.loadFrom(shared.toString());
        assertThatThrownBy(() -> generator.handle(new GenerateCodeCommand("checkout", temp.toString(), null, false)))
                .hasMessageContaining("Compensation reembolsar").hasMessageContaining("already undoes another step");
        for (String invalid : new String[]{"missing", "cobrar", "reservar-inventario"}) {
            var model = Files.writeString(temp.resolve("invalid.yaml"), Files.readString(CHECKOUT)
                    .replace("compensatingStepId: \"reembolsar\"", "compensatingStepId: \"" + invalid + "\""));
            store.loadFrom(model.toString());
            assertThatThrownBy(() -> generator.handle(new GenerateCodeCommand("checkout", temp.toString(), null, false)))
                    .hasMessageContaining("Invalid compensation " + invalid);
        }
    }
}
