package com.example.hello.greetings.application.usecases.greet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@ExtendWith(MockitoExtension.class)
class GreetUseCaseTest {

    // the real mapper (its rules are the model's): a bare mock would map to null
    @org.mockito.Spy
    com.example.hello.greetings.application.mappers.GreetInputToGreetResultMapper greetInputToGreetResultMapper =
            new com.example.hello.greetings.application.mappers.GreetInputToGreetResultMapper();

    @InjectMocks
    GreetUseCase useCase;

    @Test
    void should_execute_successfully() {
        var command = new GreetCommand("1");
        assertDoesNotThrow(() -> useCase.handle(command));
    }

    @Test
    void rejects_a_command_without_name() {
        var command = new GreetCommand(null);
        try (var validation = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            org.junit.jupiter.api.Assertions.assertTrue(validation.getValidator().validate(command).stream()
                    .anyMatch(v -> v.getPropertyPath().toString().equals("name")));
        }
    }
}
