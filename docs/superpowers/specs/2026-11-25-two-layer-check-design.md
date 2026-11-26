# How Ward checks a provider: two layers

Date: 2026-11-25. Decided with Leony after the first real Google Cloud key.

## Intent

Ward answers one question per product of a provider: **is it working right now for this project?** It does not matter
whether the product is reserved for the project (a Cloud Run service) or shared by everyone (Cloud Storage, Artifact
Registry): the app depends on it, so it has a status. "Exists" is not a status.

## The flow

```
add the key ─► inventory: which products the project uses, and where (region)
                    │
each check ─► layer 1: the provider's public status page — an incident on this product, in this region?
                    │      no
                    ▼
              layer 2: the project's own state, read with the read-only key — billing on? the resource ready?
                    │      yes
                    ▼
                   up
```

- **Inventory:** the products come from the provider with the read-only key (Google: Cloud Asset Inventory), with
  the region of each resource. Ward checks only those products, never the whole catalogue.
- **Layer 1, the provider:** the public status page (Google: `status.cloud.google.com/incidents.json`; Cloudflare and
  Neon publish one too). An open incident of impact *disruption* or *outage* on the product, in a region of the
  project's resources (or global), makes the row red with the incident's text. Read once per check run and reused for
  a minute by every project; no key needed.
- **Layer 2, the project:** with the read-only key.
  - Billing (Google: Cloud Billing `billingInfo`): billing off = **every** product red ("billing is off"), because
    the provider stops paid services.
  - The resource itself where the provider says it: Cloud Run service ready, Scheduler job's last run, the service a
    function runs on.
  - The other products (Storage, Secret Manager, Artifact Registry, Pub/Sub…): being in the inventory with billing on
    is their layer 2.
- **Order:** layer 1 first; a product red in layer 1 is not read in layer 2. The row says which layer failed.

## Not checked (anti-goal)

- **The app's own code** (a wrong key inside the app, a wrong connection): Leony's call. An error there keeps the app
  from coming up on deploy, which the provider's layer 2 already shows (a Cloud Run revision that does not get ready).
  The HTTP check Ward already has still covers a URL.

## Decisions on edge cases (builder's calls)

- **The status page does not answer:** layer 1 is skipped for that run (logged) and the last answer is kept if
  there is one; a status page down must not turn every project red.
- **Incident of impact "information":** not red; only disruption and outage.
- **Multi-region resources** (a bucket in `US`, `EU`): any incident of that product counts, since any of its
  regions may be affected.
- **Google key:** needs one more role, **Browser** (`resourcemanager.projects.get`, to read billing), and the Cloud
  Billing API on. Validation checks both, with their own messages; a key already saved without them shows the
  provider as unreadable with Google's message until it is fixed.
- The `PRESENT` status stays in the code for providers that cannot say more, but Google no longer uses it.
