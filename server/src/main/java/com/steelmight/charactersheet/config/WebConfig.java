package com.steelmight.charactersheet.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableScheduling // RoomEventBus heartbeat (ADR-002 live sync)
public class WebConfig implements WebMvcConfigurer {

    // Comma-separated allowed origins. Override per environment with CORS_ORIGINS
    // (e.g. add your Cloudflare Tunnel / Pages origin) — never use "*", the API is unauthenticated.
    private final String[] allowedOrigins;
    private final RoomChangeInterceptor roomChanges;

    public WebConfig(@Value("${app.cors.origins:https://andreiserban1609.github.io,http://localhost:5173}") String origins,
                     RoomChangeInterceptor roomChanges) {
        this.allowedOrigins = origins.split("\\s*,\\s*");
        this.roomChanges = roomChanges;
    }

    /** Every successful mutation under /api publishes a room event (ADR-002). */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(roomChanges).addPathPatterns("/api/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE")
                .allowedHeaders("*");
    }
}
