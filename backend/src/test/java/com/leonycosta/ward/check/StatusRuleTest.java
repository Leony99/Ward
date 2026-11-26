package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// One run of a product: what its provider said and, if it said "down", what it said a moment later. The second
// answer wins. Only "down" vs "not down" is a change: UP, SLEEPING and PRESENT are all "not down".
class StatusRuleTest {

    private static final Instant T0 = Instant.parse("2026-11-21T08:00:00Z");

    private final StatusRule rule = new StatusRule();

    private static ProductReport report(ProductStatus status) {
        return new ProductReport("run", "Google Cloud Run", List.of(), status,
                status.down() ? Detail.of("detail.http-status", "503") : null);
    }

    @Test
    void firstStatusUpIsRecordedButIsNoChange() {
        Outcome o = rule.decide(ProductState.initial(null, null), report(ProductStatus.UP), null, T0);

        assertThat(o.next().status()).isEqualTo(ProductStatus.UP);
        assertThat(o.record()).contains(ProductStatus.UP);
        assertThat(o.change()).isEqualTo(Change.NONE);
    }

    @Test
    void aBlipThatRecoveredOnTheRetryIsNotReported() {
        Outcome o = rule.decide(ProductState.initial(false, null), report(ProductStatus.DOWN),
                report(ProductStatus.UP), T0);

        assertThat(o.next().status()).isEqualTo(ProductStatus.UP);
        assertThat(o.change()).isEqualTo(Change.NONE);
        assertThat(o.record()).isEmpty();
    }

    @Test
    void downOnBothAnswersWentDown() {
        Outcome o = rule.decide(ProductState.initial(false, null), report(ProductStatus.DOWN),
                report(ProductStatus.DOWN), T0);

        assertThat(o.next().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(o.next().detail()).isEqualTo(Detail.of("detail.http-status", "503"));
        assertThat(o.next().downSince()).isEqualTo(T0);
        assertThat(o.record()).contains(ProductStatus.DOWN);
        assertThat(o.change()).isEqualTo(Change.WENT_DOWN);
    }

    @Test
    void aFirstStatusThatIsDownIsNews() {
        Outcome o = rule.decide(ProductState.initial(null, null), report(ProductStatus.DOWN), null, T0);

        assertThat(o.change()).isEqualTo(Change.WENT_DOWN);
    }

    @Test
    void stillDownKeepsWhenItStarted() {
        ProductState down = new ProductState(ProductStatus.DOWN, null, T0, T0, true);

        Outcome o = rule.decide(down, report(ProductStatus.DOWN), report(ProductStatus.DOWN), T0.plusSeconds(3600));

        assertThat(o.change()).isEqualTo(Change.NONE);
        assertThat(o.record()).isEmpty();
        assertThat(o.next().downSince()).isEqualTo(T0);
    }

    @Test
    void cameBackWithTheDowntime() {
        ProductState down = new ProductState(ProductStatus.DOWN, null, T0, T0, true);

        Outcome o = rule.decide(down, report(ProductStatus.UP), null, T0.plus(Duration.ofMinutes(65)));

        assertThat(o.change()).isEqualTo(Change.CAME_BACK);
        assertThat(o.record()).contains(ProductStatus.UP);
        assertThat(o.downFor()).isEqualTo(Duration.ofMinutes(65));
        assertThat(o.next().downSince()).isNull();
    }

    @Test
    void sleepingAfterDownCountsAsBack() {
        ProductState down = new ProductState(ProductStatus.DOWN, null, T0, T0, true);

        Outcome o = rule.decide(down, report(ProductStatus.SLEEPING), null, T0.plusSeconds(600));

        assertThat(o.change()).isEqualTo(Change.CAME_BACK);
        assertThat(o.next().status()).isEqualTo(ProductStatus.SLEEPING);
    }

    @Test
    void sleepingAndPresentAreNeverAChange() {
        ProductState up = new ProductState(ProductStatus.UP, null, T0, null, false);

        assertThat(rule.decide(up, report(ProductStatus.SLEEPING), null, T0).change()).isEqualTo(Change.NONE);
        assertThat(rule.decide(up, report(ProductStatus.PRESENT), null, T0).change()).isEqualTo(Change.NONE);
        assertThat(rule.decide(up, report(ProductStatus.SLEEPING), null, T0).record()).isEmpty();
    }
}
