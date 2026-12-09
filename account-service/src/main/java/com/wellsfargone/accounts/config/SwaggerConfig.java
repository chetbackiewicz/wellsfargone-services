package com.wellsfargone.accounts.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.service.ApiInfo;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;

@Configuration
public class SwaggerConfig {

    @Bean
    public Docket accountsApi() {
        return new Docket(DocumentationType.OAS_30)
                .apiInfo(
                        new ApiInfo(
                                "Account Service",
                                "Wells Fargone deposit account master",
                                "3.8",
                                null,
                                null,
                                null,
                                null,
                                java.util.Collections.emptyList()))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.wellsfargone.accounts.web"))
                .paths(PathSelectors.ant("/api/**"))
                .build();
    }
}
