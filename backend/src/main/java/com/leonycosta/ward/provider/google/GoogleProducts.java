package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;

import java.util.List;
import java.util.Map;

// The Google Cloud products Ward shows, in the order of the rows: the name on the row, the name on Google's status page
// (layer 1 of the check, GoogleStatusPage) and the inventory types that make each one.
// Only these are asked to Cloud Asset Inventory: the rest of a project (networks, service accounts, enabled APIs…)
// is not a product a person thinks of as part of the app.
final class GoogleProducts {

    record Product(String key, String name, String statusTitle, List<String> assetTypes) {
    }

    static final String CLOUD_RUN = "cloud-run";
    static final String CLOUD_SCHEDULER = "cloud-scheduler";
    static final String CLOUD_FUNCTIONS = "cloud-functions";

    static final List<Product> ALL = List.of(
            new Product(CLOUD_RUN, "Google Cloud Run", "Cloud Run", List.of("run.googleapis.com/Service")),
            new Product(CLOUD_SCHEDULER, "Cloud Scheduler", "Google Cloud Scheduler", List.of("cloudscheduler.googleapis.com/Job")),
            new Product("cloud-run-jobs", "Cloud Run Jobs", "Cloud Run", List.of("run.googleapis.com/Job")),
            new Product(CLOUD_FUNCTIONS, "Cloud Functions", "Google Cloud Functions",
                    List.of("cloudfunctions.googleapis.com/CloudFunction", "cloudfunctions.googleapis.com/Function")),
            new Product("cloud-sql", "Cloud SQL", "Google Cloud SQL", List.of("sqladmin.googleapis.com/Instance")),
            new Product("cloud-storage", "Cloud Storage", "Google Cloud Storage", List.of("storage.googleapis.com/Bucket")),
            new Product("secret-manager", "Secret Manager", "Secret Manager", List.of("secretmanager.googleapis.com/Secret")),
            new Product("artifact-registry", "Artifact Registry", "Artifact Registry", List.of("artifactregistry.googleapis.com/Repository")),
            new Product("pubsub", "Pub/Sub", "Google Cloud Pub/Sub", List.of("pubsub.googleapis.com/Topic")),
            new Product("cloud-tasks", "Cloud Tasks", "Google Cloud Tasks", List.of("cloudtasks.googleapis.com/Queue")),
            new Product("firestore", "Firestore", "Cloud Firestore", List.of("firestore.googleapis.com/Database")),
            new Product("compute-engine", "Compute Engine", "Google Compute Engine", List.of("compute.googleapis.com/Instance")),
            new Product("bigquery", "BigQuery", "Google BigQuery", List.of("bigquery.googleapis.com/Dataset")));

    // What GoogleCloudProvider checks, product by product (keep in step with its inspect). Cloud Functions are read
    // through the Cloud Run services they run on, so they get Cloud Run's checks.
    private static final List<Check> RUN_CHECKS = List.of(
            Check.down("catalog.google-run-not-ready"),
            Check.warning("catalog.google-run-revision-failed"));
    private static final Map<String, List<Check>> CHECKS = Map.of(
            CLOUD_RUN, RUN_CHECKS,
            CLOUD_FUNCTIONS, RUN_CHECKS,
            CLOUD_SCHEDULER, List.of(Check.down("catalog.google-job-failed")));

    static Catalog catalog() {
        return new Catalog("https://status.cloud.google.com",
                List.of(Check.down("catalog.google-billing-off")),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusTitle(),
                        CHECKS.getOrDefault(p.key(), List.of(Check.EXISTS)))).toList());
    }

    static List<String> assetTypes() {
        return ALL.stream().flatMap(p -> p.assetTypes().stream()).toList();
    }

    private GoogleProducts() {
    }
}
