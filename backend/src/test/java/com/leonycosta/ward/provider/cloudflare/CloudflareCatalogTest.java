package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.CatalogFiles;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// Cloudflare's catalog, a data file (catalog/cloudflare.json): it loads, its keys are unique, every product says where
// its resources are listed and which field names them, every status component exists on cloudflarestatus.com (checked
// against a copy of its "Cloudflare Sites and Services" components), and every check has its texts.
class CloudflareCatalogTest {

    @Test
    void theFileLoadsWithTheProductsAndPermissions() {
        CloudflareProducts.Product workers = CloudflareProducts.byKey("workers");
        assertThat(workers.name()).isEqualTo("Cloudflare Workers");
        assertThat(workers.statusComponent()).isEqualTo("Workers");
        assertThat(workers.list()).isEqualTo("/workers/scripts");
        assertThat(workers.nameField()).isEqualTo("id");
        assertThat(CloudflareProducts.byKey("r2").listField()).isEqualTo("buckets");
        assertThat(CloudflareProducts.REQUIRED).contains("Workers Scripts Read", "Zone Read");
        assertThat(CloudflareProducts.catalog().statusPage()).isEqualTo("https://www.cloudflarestatus.com");
    }

    @Test
    void keysAreUniqueAndEveryProductSaysWhereItsResourcesAre() {
        Set<String> keys = new HashSet<>();
        for (CloudflareProducts.Product p : CloudflareProducts.ALL) {
            assertThat(keys.add(p.key())).as("key %s twice", p.key()).isTrue();
            assertThat(p.list()).as(p.key()).startsWith("/");
            assertThat(p.nameField()).as(p.key()).isNotBlank();
        }
    }

    @Test
    void everyStatusComponentExistsOnCloudflaresStatusPage() {
        Set<String> official = CatalogFiles.officialNames("cloudflare-status-components.txt");
        List<String> unknown = CloudflareProducts.ALL.stream().map(CloudflareProducts.Product::statusComponent)
                .filter(c -> !official.contains(c)).toList();

        assertThat(unknown).as("components cloudflarestatus.com does not have").isEmpty();
    }

    @Test
    void everyCheckHasItsTextInBothLanguages() {
        for (String code : CatalogFiles.codes(CloudflareProducts.catalog())) {
            assertThat(CatalogFiles.screenText("en", code)).as("en: %s", code).isNotBlank();
            assertThat(CatalogFiles.screenText("pt-BR", code)).as("pt-BR: %s", code).isNotBlank();
        }
    }
}
