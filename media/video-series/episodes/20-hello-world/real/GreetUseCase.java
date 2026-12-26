package com.example.hello.greetings.application.usecases.greet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@org.springframework.validation.annotation.Validated
public class GreetUseCase {

    final com.example.hello.greetings.application.mappers.GreetInputToGreetResultMapper greetInputToGreetResultMapper;

    public GreetResult handle(@jakarta.validation.Valid GreetCommand command) {
        GreetResult result = null;
        var greetInputToGreetResult = greetInputToGreetResultMapper.map(new com.example.hello.greetings.application.mappers.dto.GreetInput(command.name()));
        result = new GreetResult(greetInputToGreetResult.greeting());
        return result;
    }

}
