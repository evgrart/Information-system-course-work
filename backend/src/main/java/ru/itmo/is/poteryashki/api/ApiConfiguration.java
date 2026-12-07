package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ApiConfiguration {
    static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI courseworkApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Потеряшки API")
                        .version("1.0")
                        .description("""
                                Зарегистрируйтесь или войдите через UC-01. Скопируйте accessToken из ответа
                                и вставьте его в Authorize. Для операций модератора войдите под отдельным профилем.
                                """.strip()))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
