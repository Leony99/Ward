package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import com.leonycosta.ward.project.ReportMode;
import com.leonycosta.ward.project.Schedule;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.ProviderRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The time a tick takes when providers are slow: projects run at the same time, and a provider that goes past the
// ceiling does not hold the others. Unit tests of the tick, without Spring and without a database.
class CheckServiceTimingTest {

    private static final UUID PRODUCT = UUID.randomUUID();

    // a provider whose answer depends on the connection (by its provider key)
    private static Provider provider(String key, Function<ProviderConnection, Inspection> answer) {
        return new Provider() {
            public String key() {
                return key;
            }

            public String name() {
                return key;
            }

            public Inspection inspect(ProviderConnection connection) {
                return answer.apply(connection);
            }
        };
    }

    private static Inspection oneProductUp() {
        return new Inspection(List.of(new ProductReport("run", "Run", List.of(), ProductStatus.UP, null)));
    }

    private static MonitoredProject project(String... providers) {
        List<MonitoredConnection> connections = java.util.Arrays.stream(providers)
                .map(p -> new MonitoredConnection(UUID.randomUUID(), p, p, null, List.of()))
                .toList();
        return new MonitoredProject(UUID.randomUUID(), "Pack", UUID.randomUUID(), Schedule.defaults(),
                ReportMode.CHANGES, connections);
    }

    // a tick where every project counts as just saved, so all of them run
    private static CheckService service(List<MonitoredProject> projects, CurrentState state, Duration ceiling,
                                        Provider... providers) {
        MonitoredProjectCache cache = mock(MonitoredProjectCache.class);
        when(cache.projects()).thenReturn(projects);
        when(cache.takeSaved()).thenReturn(Set.copyOf(projects.stream().map(MonitoredProject::projectId).toList()));
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        for (Provider p : providers) {
            beans.addBean(p.key(), p);
        }
        ProductSync sync = mock(ProductSync.class);
        when(sync.sync(any(), any())).thenReturn(Optional.of(
                new ProductSync.Synced(Map.of("run", PRODUCT), Set.of(), false)));
        StatusEventRepository events = mock(StatusEventRepository.class);
        when(events.findFirstByProductIdOrderByOccurredAtDesc(any())).thenReturn(Optional.empty());
        return new CheckService(cache, state, new ProviderRegistry(beans.getBeanProvider(Provider.class)), sync,
                new StatusRule(), events, mock(AlertService.class), mock(com.leonycosta.ward.crypto.Encryptor.class),
                Clock.systemUTC(), ceiling, Duration.ZERO);
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void projectsRunInParallel() {
        Provider oneSecond = provider("slow", c -> {
            pause(1000);
            return oneProductUp();
        });
        CheckService service = service(List.of(project("slow"), project("slow")), new CurrentState(),
                Duration.ofSeconds(5), oneSecond);

        long start = System.nanoTime();
        assertThat(service.tick()).hasValue(2);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(1800));
    }

    @Test
    void aProviderPastTheCeilingDoesNotHoldTheOthers() {
        Provider stuck = provider("stuck", c -> {
            pause(5000);
            return oneProductUp();
        });
        Provider fast = provider("fast", c -> oneProductUp());
        CurrentState state = new CurrentState();
        CheckService service = service(List.of(project("stuck", "fast")), state, Duration.ofMillis(300), stuck, fast);

        long start = System.nanoTime();
        service.tick();

        // the stuck one is tried twice (300 ms each); the fast one is decided anyway
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(2000));
        assertThat(state.of(PRODUCT)).map(ProductState::status).contains(ProductStatus.UP);
    }
}
