package com.wellsfargone.payments.config;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
public class ClientConfig {

    @Bean
    public RestTemplate accountRestTemplate(
            RestTemplateBuilder builder, AccountServiceProperties props) {
        // Without an explicit factory, Boot 3.4+ picks the JDK HttpClient, which changes the
        // request headers (h2c upgrade offer, gzip) and the I/O error messages operators read.
        // HttpURLConnection keeps the transport Boot 2.7 used.
        return builder.requestFactoryBuilder(ClientHttpRequestFactoryBuilder.simple())
                .rootUri(props.getBaseUrl())
                .basicAuthentication(props.getUsername(), requirePassword(props.getPassword()))
                .connectTimeout(props.getConnectTimeout())
                .readTimeout(props.getReadTimeout())
                .build();
    }

    static String requirePassword(String password) {
        // @ConfigurationProperties binding leaves an unresolvable ${...} placeholder as literal
        // text instead of failing, so a missing ACCOUNT_SERVICE_PASSWORD would otherwise be sent.
        if (password == null || password.isBlank() || password.startsWith("${")) {
            throw new IllegalStateException(
                    "wellsfargone.accounts.password is not set: export ACCOUNT_SERVICE_PASSWORD"
                            + " (see .env.example)");
        }
        return password;
    }
}
