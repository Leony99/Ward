package com.leonycosta.ward.check;

import com.leonycosta.ward.check.MonitoredConnection.KnownProduct;
import com.leonycosta.ward.project.ProjectProvider;
import com.leonycosta.ward.project.ProjectProviderRepository;
import com.leonycosta.ward.project.ProviderProduct;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// Keeps the stored products of a connection (provider_product) in line with what its provider reports:
//   - a product that appears is inserted; one that disappears is deleted, with its history;
//   - a changed name, resource list, order or background mark is updated;
//   - nothing changed (the usual case) = no database access at all, so Ward's Neon keeps sleeping.
// A product key reported twice in one inspection counts once (the first one).
@Component
public class ProductSync {

    // productIds: each reported product's id, by key; removed: the products that left; changed: the database changed
    public record Synced(Map<String, UUID> productIds, Set<UUID> removed, boolean changed) {
    }

    private final ProjectProviderRepository connections;
    private final TransactionTemplate tx;

    public ProductSync(ProjectProviderRepository connections, TransactionTemplate tx) {
        this.connections = connections;
        this.tx = tx;
    }

    // The products in the provider's order, each key once
    public static List<ProductReport> distinct(Inspection inspection) {
        Map<String, ProductReport> byKey = new LinkedHashMap<>();
        for (ProductReport p : inspection.products()) {
            byKey.putIfAbsent(p.product(), p);
        }
        return List.copyOf(byKey.values());
    }

    // empty: the connection no longer exists (its provider was removed from the project during the run)
    public Optional<Synced> sync(MonitoredConnection known, Inspection inspection) {
        List<ProductReport> reported = distinct(inspection);
        if (sameAs(known.products(), reported)) {
            Map<String, UUID> ids = new HashMap<>();
            known.products().forEach(p -> ids.put(p.product(), p.id()));
            return Optional.of(new Synced(ids, Set.of(), false));
        }
        return tx.execute(status -> connections.findById(known.connectionId()).map(c -> write(c, reported)));
    }

    private static boolean sameAs(List<KnownProduct> known, List<ProductReport> reported) {
        if (known.size() != reported.size()) {
            return false;
        }
        for (int i = 0; i < known.size(); i++) {
            KnownProduct k = known.get(i);
            ProductReport r = reported.get(i);
            if (!k.product().equals(r.product()) || !k.name().equals(r.name())
                    || !k.resources().equals(r.resources()) || k.position() != i || k.background() != r.background()) {
                return false;
            }
        }
        return true;
    }

    private Synced write(ProjectProvider connection, List<ProductReport> reported) {
        Map<String, ProviderProduct> stored = new HashMap<>();
        connection.getProducts().forEach(p -> stored.put(p.getProduct(), p));
        Set<String> keys = new HashSet<>();
        reported.forEach(r -> keys.add(r.product()));

        Set<UUID> removed = new HashSet<>();
        connection.getProducts().removeIf(p -> {
            boolean gone = !keys.contains(p.getProduct());
            if (gone) {
                removed.add(p.getId());
            }
            return gone;
        });

        List<ProviderProduct> inOrder = new ArrayList<>();
        for (int i = 0; i < reported.size(); i++) {
            ProductReport r = reported.get(i);
            ProviderProduct product = stored.get(r.product());
            if (product == null) {
                product = new ProviderProduct(connection, r.product());
                connection.getProducts().add(product);
            }
            product.setName(r.name());
            product.setResources(String.join("\n", r.resources()));
            product.setPosition(i);
            product.setBackground(r.background());
            inOrder.add(product);
        }
        // the connection is managed (loaded in this transaction): flush persists the new products in place, giving
        // these same objects their ids (save() would merge and hand back copies, leaving these without ids)
        connections.flush();

        Map<String, UUID> ids = new HashMap<>();
        inOrder.forEach(p -> ids.put(p.getProduct(), p.getId()));
        return new Synced(ids, removed, true);
    }
}
