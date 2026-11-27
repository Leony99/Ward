package com.leonycosta.ward.provider;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// A product the app does not depend on (background: what the provider creates by itself, like Google's build bucket)
// can be watched, but it never turns a project red: at worst it is a warning, with the same reason.
class ProductReportTest {

    private static final Detail OUTAGE = Detail.of("detail.provider-incident", "Cloud Logging is failing");

    @Test
    void aBackgroundProductDownIsOnlyAWarningWithTheSameReason() {
        ProductReport r = new ProductReport("cloud-logging", "Cloud Logging", List.of("_Default"), ProductStatus.DOWN, OUTAGE, true);

        assertThat(r.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(r.detail()).isEqualTo(OUTAGE);
        assertThat(r.background()).isTrue();
    }

    @Test
    void aBackgroundProductUpOrWarningStaysAsItIs() {
        assertThat(new ProductReport("x", "X", List.of(), ProductStatus.UP, null, true).status()).isEqualTo(ProductStatus.UP);
        assertThat(new ProductReport("x", "X", List.of(), ProductStatus.WARNING, OUTAGE, true).status()).isEqualTo(ProductStatus.WARNING);
    }

    @Test
    void anAppProductDownStaysDownAndIsTheDefault() {
        ProductReport r = new ProductReport("cloud-run", "Google Cloud Run", List.of("pack-api"), ProductStatus.DOWN, OUTAGE);

        assertThat(r.background()).isFalse();
        assertThat(r.status()).isEqualTo(ProductStatus.DOWN);
    }
}
