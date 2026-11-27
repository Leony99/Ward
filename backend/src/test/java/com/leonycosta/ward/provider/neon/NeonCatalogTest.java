package com.leonycosta.ward.provider.neon;

import com.leonycosta.ward.provider.CatalogFiles;
import com.leonycosta.ward.provider.ProductStatus;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// Neon's catalog, a data file (catalog/neon.json) like Google's and Cloudflare's: every component of neonstatus.com is a
// product Ward watches or says why no project shows it (checked against a copy of the page's components), the database
// has a state, and every other product is found in the database itself.
class NeonCatalogTest {

    @Test
    void theDatabaseIsAProductWithAState() {
        NeonProducts.Product postgres = NeonProducts.byKey("postgres");
        assertThat(postgres.name()).isEqualTo("Neon Postgres");
        assertThat(postgres.statusComponent()).isEqualTo("Database Connectivity");
        assertThat(postgres.states()).containsEntry("connected", ProductStatus.UP).containsEntry("unreachable", ProductStatus.DOWN);
        assertThat(NeonProducts.catalog().statusPage()).isEqualTo("https://neonstatus.com");
    }

    @Test
    void everyComponentOfNeonsStatusPageIsWatchedOrSaysWhyItCannotBe() {
        Set<String> official = CatalogFiles.officialNames("neon-status-components.txt");
        Set<String> covered = new HashSet<>();
        NeonProducts.ALL.forEach(p -> covered.add(p.statusComponent()));
        covered.addAll(NeonProducts.NOT_DETECTABLE.keySet());

        assertThat(official.stream().filter(c -> !covered.contains(c)).sorted().toList())
                .as("components the catalog leaves out").isEmpty();
        assertThat(covered).allMatch(official::contains);
        assertThat(NeonProducts.NOT_DETECTABLE.values()).allMatch(why -> why != null && !why.isBlank());
    }

    @Test
    void everyProductButTheDatabaseIsFoundInTheDatabase() {
        assertThat(NeonProducts.ALL.stream().filter(p -> !p.key().equals("postgres")))
                .allMatch(p -> p.foundBy() != null && p.foundBy().strip().toUpperCase().startsWith("SELECT"));
    }
}
