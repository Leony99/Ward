package com.leonycosta.ward.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

// The tests' database: a fresh PostgreSQL, in a Docker container, created when the tests start and removed when
// they finish. @ServiceConnection makes Spring use this container's URL, user and password instead of the
// spring.datasource.* in application.properties.
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        // same version as the production database (Neon) and docker-compose.yml
        return new PostgreSQLContainer("postgres:18");
    }

    // two providers that exist only in the tests (see FakeProvider)
    @Bean
    FakeProvider fakeProvider() {
        return new FakeProvider("fake", "Fake Cloud");
    }

    @Bean
    FakeProvider otherFakeProvider() {
        return new FakeProvider("fake-two", "Other Cloud");
    }

    // a test provider that needs a key (see FakeKeyProvider)
    @Bean
    FakeKeyProvider fakeKeyProvider() {
        return new FakeKeyProvider();
    }

    // a test provider whose key reaches more than the project: the resources are chosen (see FakePickProvider)
    @Bean
    FakePickProvider fakePickProvider() {
        return new FakePickProvider();
    }
}
