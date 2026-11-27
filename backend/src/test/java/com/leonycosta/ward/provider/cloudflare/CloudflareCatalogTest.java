package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.CatalogFiles;
import com.leonycosta.ward.provider.ProductStatus;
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
        assertThat(workers.list()).isEqualTo("/accounts/{account}/workers/scripts");
        assertThat(workers.nameField()).isEqualTo("id");
        assertThat(CloudflareProducts.byKey("r2").listField()).isEqualTo("buckets");
        assertThat(CloudflareProducts.REQUIRED).containsExactly("Zone Read");
        assertThat(CloudflareProducts.catalog().statusPage()).isEqualTo("https://www.cloudflarestatus.com");
    }

    @Test
    void keysAreUniqueAndEveryProductSaysHowItIsFound() {
        Set<String> keys = new HashSet<>();
        for (CloudflareProducts.Product p : CloudflareProducts.ALL) {
            assertThat(keys.add(p.key())).as("key %s twice", p.key()).isTrue();
            boolean listed = p.list() != null;
            assertThat(listed || p.zoneFeature() || p.zoneSetting() != null).as("%s is found no way", p.key()).isTrue();
            if (listed) {
                assertThat(p.list()).as(p.key()).startsWith("/");
                assertThat(p.whole() || (p.nameField() != null && !p.nameField().isBlank())).as(p.key()).isTrue();
            }
        }
    }

    @Test
    void everyStatusComponentExistsOnCloudflaresStatusPage() {
        Set<String> official = CatalogFiles.officialNames("cloudflare-status-components.txt");
        List<String> unknown = CloudflareProducts.ALL.stream().flatMap(p -> p.statusComponents().stream())
                .filter(c -> !official.contains(c)).toList();

        assertThat(unknown).as("components cloudflarestatus.com does not have").isEmpty();
    }

    @Test
    void everyComponentOfCloudflaresStatusPageIsWatchedOrSaysWhyItCannotBe() {
        Set<String> official = CatalogFiles.officialNames("cloudflare-status-components.txt");
        Set<String> covered = new HashSet<>();
        CloudflareProducts.ALL.forEach(p -> covered.addAll(p.statusComponents()));
        covered.addAll(CloudflareProducts.NOT_DETECTABLE.keySet());

        assertThat(official.stream().filter(c -> !covered.contains(c)).sorted().toList())
                .as("components the catalog leaves out").isEmpty();
        assertThat(CloudflareProducts.NOT_DETECTABLE.keySet()).allMatch(official::contains);
        assertThat(CloudflareProducts.NOT_DETECTABLE.values()).allMatch(why -> why != null && !why.isBlank());
    }

    @Test
    void aProductWithAStateTableSaysWhichValueIsUpAndWhereTheStateIs() {
        for (CloudflareProducts.Product p : CloudflareProducts.ALL) {
            if (!p.states().isEmpty()) {
                assertThat(p.states()).as(p.key()).containsValue(ProductStatus.UP);
                assertThat(p.stateField()).as(p.key()).isNotBlank();
            }
        }
    }

    @Test
    void everyCheckHasItsTextInBothLanguages() {
        for (String code : CatalogFiles.codes(CloudflareProducts.catalog())) {
            assertThat(CatalogFiles.screenText("en", code)).as("en: %s", code).isNotBlank();
            assertThat(CatalogFiles.screenText("pt-BR", code)).as("pt-BR: %s", code).isNotBlank();
        }
    }
}
