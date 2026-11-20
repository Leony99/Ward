package com.leonycosta.ward.support;

import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;

// The application's texts (messages*.properties) for unit tests without Spring, set up like Spring Boot does it.
public final class TestMessages {

    private TestMessages() {
    }

    public static MessageSource messageSource() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
