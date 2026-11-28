package com.promptguard.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger / OpenAPI documentation.
 *
 * <p>springdoc reads every {@code @RestController} at startup (URLs, request/response records,
 * validation annotations) and generates:
 * <ul>
 *   <li>{@code /v3/api-docs}: the machine-readable OpenAPI spec (JSON). Other teams can generate
 *       client code from it.</li>
 *   <li>{@code /swagger-ui.html}: an interactive web page to read AND try every endpoint.</li>
 * </ul>
 * Documentation generated from the code can't drift out of date the way a hand-written wiki does.
 *
 * <p>This bean adds the title/description and tells Swagger UI that requests need
 * {@code Authorization: Bearer pg_...}, so the "Authorize" button appears.
 */
@Configuration
public class OpenApiConfig {

    private static final String SCHEME = "apiKey";

    @Bean
    public OpenAPI promptGuardOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("PromptGuard API")
                        .version("1.0")
                        .description("""
                                Privacy firewall between employees and AI tools.
                                **Gateway:** `POST /v1/chat/completions` (OpenAI-compatible).
                                **Admin API:** `/api/v1/**`.
                                Click **Authorize** and paste your PromptGuard key (`pg_...`)."""))
                .components(new Components().addSecuritySchemes(SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .description("PromptGuard API key, e.g. pg_Xb3k...")))
                .addSecurityItem(new SecurityRequirement().addList(SCHEME));
    }
}
