package com.wellsfargone.payments.config;

import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
public class ClientConfig {

    @Bean
    public RestTemplate accountRestTemplate(RestTemplateBuilder builder, AccountServiceProperties props) {
        return builder
                .rootUri(props.getBaseUrl())
                .basicAuthentication(props.getUsername(), props.getPassword())
                .setConnectTimeout(props.getConnectTimeout())
                .setReadTimeout(props.getReadTimeout())
                .build();
    }
}
