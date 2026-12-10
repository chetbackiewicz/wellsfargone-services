package com.wellsfargone.accounts.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.yaml.JacksonYamlHttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /**
     * springdoc depends on jackson-dataformat-yaml, and Spring MVC registers a YAML converter
     * whenever that is on the classpath, which would make the API read and write application/yaml.
     * The API is JSON only (YAML requests got 415 and 406 before springdoc), so the converter is
     * removed. springdoc writes /v3/api-docs.yaml itself and does not use it.
     */
    @Override
    public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
        builder.configureMessageConvertersList(
                converters ->
                        converters.removeIf(
                                converter -> converter instanceof JacksonYamlHttpMessageConverter));
    }
}
