package com.socialmedia.admin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "admin")
public record AdminProperties(Jwt jwt, Cookie cookie, List<String> allowedOrigins, Bootstrap bootstrap) {
    public record Jwt(String secret, long accessTtlSeconds, long refreshTtlSeconds) {}
    public record Cookie(boolean secure) {}
    public record Bootstrap(String email, String password) {}
}
