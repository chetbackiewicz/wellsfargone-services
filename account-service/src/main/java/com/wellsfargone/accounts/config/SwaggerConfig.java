package com.wellsfargone.accounts.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    /**
     * Same title, description and version as the springfox Docket it replaces. Which controllers
     * and paths are documented is set by springdoc.packages-to-scan and springdoc.paths-to-match in
     * application.yml.
     */
    @Bean
    public OpenAPI accountsApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("Account Service")
                                .description("Wells Fargone deposit account master")
                                .version("3.8"));
    }
}
