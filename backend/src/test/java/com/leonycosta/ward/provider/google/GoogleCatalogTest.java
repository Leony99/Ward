package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.CatalogFiles;
import com.leonycosta.ward.provider.Catalog;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// Google Cloud's catalog, a data file (catalog/google-cloud.json): it loads, its keys and asset types are unique, every
// name it gives Google's status page exists there (checked against a copy of status.cloud.google.com/products.json),
// and every check has a text on the screen in both languages.
class GoogleCatalogTest {

    @Test
    void theFileLoadsWithTheProductsWardKnows() {
        assertThat(GoogleProducts.ALL).isNotEmpty();
        GoogleProducts.Product run = GoogleProducts.ALL.stream().filter(p -> p.key().equals("cloud-run")).findFirst().orElseThrow();
        assertThat(run.name()).isEqualTo("Google Cloud Run");
        assertThat(run.statusTitle()).isEqualTo("Cloud Run");
        assertThat(run.assetTypes()).containsExactly("run.googleapis.com/Service");
        assertThat(GoogleProducts.catalog().statusPage()).isEqualTo("https://status.cloud.google.com");
    }

    @Test
    void keysAndAssetTypesAreUnique() {
        Set<String> keys = new HashSet<>();
        Set<String> types = new HashSet<>();
        for (GoogleProducts.Product p : GoogleProducts.ALL) {
            assertThat(keys.add(p.key())).as("key %s twice", p.key()).isTrue();
            for (String t : p.assetTypes()) {
                assertThat(types.add(t)).as("asset type %s twice", t).isTrue();
            }
        }
    }

    @Test
    void everyStatusTitleExistsOnGooglesStatusPage() {
        Set<String> official = CatalogFiles.officialNames("google-status-titles.txt");
        List<String> unknown = GoogleProducts.ALL.stream().flatMap(p -> p.statusTitles().stream())
                .filter(t -> !official.contains(t)).distinct().toList();

        assertThat(unknown).as("names Google's status page does not have").isEmpty();
    }

    @Test
    void everyProductOnGooglesStatusPageIsWatchedOrSaysWhyItCannotBe() {
        Set<String> official = CatalogFiles.officialNames("google-status-titles.txt");
        Set<String> covered = new HashSet<>();
        GoogleProducts.ALL.forEach(p -> covered.addAll(p.statusTitles()));
        covered.addAll(GoogleProducts.NOT_DETECTABLE.keySet());

        assertThat(official.stream().filter(t -> !covered.contains(t)).sorted().toList())
                .as("products of Google's status page the catalog leaves out").isEmpty();
        assertThat(GoogleProducts.NOT_DETECTABLE.keySet()).allMatch(official::contains);
        assertThat(GoogleProducts.NOT_DETECTABLE.values()).allMatch(reason -> reason != null && !reason.isBlank());
    }

    @Test
    void everyProductIsFoundByAResourceTypeOrAnApi() {
        assertThat(GoogleProducts.ALL.stream()
                .filter(p -> p.assetTypes().isEmpty() && p.apis().isEmpty()).map(GoogleProducts.Product::key).toList())
                .as("products Ward could never find").isEmpty();
    }

    @Test
    void aProductWithAStateTableSaysWhichValueIsUp() {
        List<String> without = GoogleProducts.ALL.stream()
                .filter(p -> !p.states().isEmpty() && !p.states().containsValue(com.leonycosta.ward.provider.ProductStatus.UP))
                .map(GoogleProducts.Product::key).toList();

        assertThat(without).as("state tables without an up value").isEmpty();
        assertThat(GoogleProducts.ALL.stream().filter(p -> !p.states().isEmpty()).count()).isGreaterThan(15);
    }

    @Test
    void everyCheckHasItsTextInBothLanguages() {
        Catalog catalog = GoogleProducts.catalog();
        for (String code : CatalogFiles.codes(catalog)) {
            assertThat(CatalogFiles.screenText("en", code)).as("en: %s", code).isNotBlank();
            assertThat(CatalogFiles.screenText("pt-BR", code)).as("pt-BR: %s", code).isNotBlank();
        }
    }
}
