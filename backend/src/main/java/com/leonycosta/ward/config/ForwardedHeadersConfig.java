package com.leonycosta.ward.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Set;

// Ward runs behind Cloud Run's front end, which sets X-Forwarded-Proto (https) and X-Forwarded-For. Those are read
// (Spring's ForwardedHeaderFilter), so the sign-in's return address is https. The other forwarded headers
// (X-Forwarded-Host, -Port, -Prefix, Forwarded) are not set by Cloud Run, so they could only come from the visitor:
// they are dropped first, and Ward's addresses are always built from its own host.
// (server.forward-headers-strategy=none: this replaces Spring Boot's own registration of the filter.)
@Configuration
public class ForwardedHeadersConfig {

    static final Set<String> UNTRUSTED = Set.of("forwarded", "x-forwarded-host", "x-forwarded-port",
            "x-forwarded-prefix", "x-forwarded-server", "x-forwarded-ssl");

    @Bean
    FilterRegistrationBean<OncePerRequestFilter> forwardedHeaders() {
        ForwardedHeaderFilter forwarded = new ForwardedHeaderFilter();
        OncePerRequestFilter filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                forwarded.doFilter(new WithoutUntrusted(request), response, chain);
            }
        };
        FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    private static final class WithoutUntrusted extends HttpServletRequestWrapper {

        WithoutUntrusted(HttpServletRequest request) {
            super(request);
        }

        private static boolean untrusted(String name) {
            return name != null && UNTRUSTED.contains(name.toLowerCase(Locale.ROOT));
        }

        @Override
        public String getHeader(String name) {
            return untrusted(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return untrusted(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !untrusted(name)).toList());
        }
    }
}
