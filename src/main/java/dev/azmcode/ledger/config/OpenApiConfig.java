package dev.azmcode.ledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadata for the generated OpenAPI document and Swagger UI (/swagger-ui.html, /v3/api-docs). */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI neracaOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Neraca API")
                .version("0.2.0")
                .description("""
                        Double-entry ledger with idempotent, deadlock-free money transfers.

                        **POST /transfers** requires an `Idempotency-Key` header. Replaying the same key with the \
                        same body returns the original transfer and moves no money; the same key with a different \
                        body is rejected with 409.

                        Errors are `application/problem+json`: 400 invalid input, 404 unknown account, \
                        409 key reused with a different payload (or duplicate account), 422 insufficient funds."""));
    }
}
