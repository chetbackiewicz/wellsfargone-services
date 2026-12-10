package com.wellsfargone.payments.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wellsfargone.accounts")
@ConstructorBinding
public class AccountServiceProperties {

    private final String baseUrl;
    private final String username;
    private final String password;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    public AccountServiceProperties(
            String baseUrl,
            String username,
            String password,
            @DefaultValue("2s") Duration connectTimeout,
            @DefaultValue("5s") Duration readTimeout) {
        this.baseUrl = baseUrl;
        this.username = username;
        this.password = password;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }
}
