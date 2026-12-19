package com.thalha.candidates.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    OpenAPI candidateServiceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Candidate Service API")
                .version("v1")
                .description("Create, read, update, delete, search and filter candidates."));
    }
}
