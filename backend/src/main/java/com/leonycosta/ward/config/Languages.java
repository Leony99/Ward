package com.leonycosta.ward.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

// The languages Ward speaks: English (the default) and Brazilian Portuguese.
//
//   - Screens and API errors: the language the browser asks for (Accept-Language). Any Portuguese ("pt", "pt-PT")
//     becomes pt-BR; any other language becomes English.
//   - Alerts: the language the project owner saved in the account (users.locale); none saved = English.
//
// The texts live in src/main/resources/messages.properties (English) and messages_pt_BR.properties.
@Configuration
public class Languages {

    public static final Locale PT_BR = Locale.of("pt", "BR");
    public static final List<Locale> SUPPORTED = List.of(Locale.ENGLISH, PT_BR);

    // The bean must be called "localeResolver": that is the name Spring MVC looks for
    @Bean
    LocaleResolver localeResolver() {
        AcceptHeaderLocaleResolver resolver = new AcceptHeaderLocaleResolver();
        resolver.setSupportedLocales(SUPPORTED);
        resolver.setDefaultLocale(Locale.ENGLISH);
        return resolver;
    }

    // The tag the screen may save in the account: exactly "en" or "pt-BR"
    public static Optional<String> savable(String tag) {
        return SUPPORTED.stream().map(Locale::toLanguageTag).filter(t -> t.equals(tag)).findFirst();
    }

    // The saved tag as a Locale; null or unknown = English
    public static Locale of(String savedTag) {
        return savable(savedTag).map(Locale::forLanguageTag).orElse(Locale.ENGLISH);
    }
}
