package com.pavankumar.tickera.notification.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the OpenAPI metadata shown in the Swagger UI for this service.
 */
@Configuration
public class OpenApiConfig {

    private static final String API_TITLE   = "Tickera Notification API";
    private static final String API_VERSION = "v1";
    private static final String LICENSE     = "MIT";

    @Bean
    public OpenAPI notificationOpenApi() {
        return new OpenAPI().info(new Info()
                .title(API_TITLE)
                .version(API_VERSION)
                .description("Notifications materialised from booking and payment events.")
                .license(new License().name(LICENSE)));
    }
}
