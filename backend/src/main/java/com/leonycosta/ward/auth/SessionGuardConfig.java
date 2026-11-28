package com.leonycosta.ward.auth;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// SessionGuard runs before every /api call
@Configuration
public class SessionGuardConfig implements WebMvcConfigurer {

    private final SessionGuard guard;

    public SessionGuardConfig(SessionGuard guard) {
        this.guard = guard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(guard).addPathPatterns("/api/**");
    }
}
