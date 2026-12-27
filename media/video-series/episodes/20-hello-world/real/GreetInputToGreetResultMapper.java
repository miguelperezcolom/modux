package com.example.hello.greetings.application.mappers;

import com.example.hello.greetings.application.mappers.dto.GreetInput;
import com.example.hello.greetings.application.mappers.dto.GreetResult;
import org.springframework.stereotype.Component;

@Component
public class GreetInputToGreetResultMapper {

    public GreetResult map(GreetInput source) {
        var mapped = new GreetResult(
            ("Hello, " + java.util.Objects.toString(source.name(), ""))
        );
        return mapped;
    }

}
