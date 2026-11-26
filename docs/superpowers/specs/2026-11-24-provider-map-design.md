# Provider map (phase 2, step 1: the base) — design

Date: 2026-11-24. Status: draft, waiting for Leony's approval. Branch: `feature/provider-map`.

## Intent

Today a project is a stack of hand-made **components** (name + provider label + address) and Ward checks each address with an HTTP GET. Phase 2 turns the map into the real architecture: each box is a **provider** connected to the project (Cloudflare, Google Cloud, Neon), and inside it are the **products** Ward finds through that provider's API (Cloudflare Workers; Google Cloud Run, Cloud Scheduler, Secret Manager…), each with its status.

Why: that is Ward's difference from UptimeRobot and similar tools. They only say "it answers or not"; Ward shows the deploy, the database asleep, the quota, the errors, per product, without the owner typing anything but the connection.

This document covers **only the base**: the new model, the map, the provider contract and the removal of components. No real provider is part of it. **Google Cloud is the next step**, with its own spec; Cloudflare and Neon come after it, one at a time. Leony chose to build the base on its own first (approach 1 below).

## Decisions taken with Leony

- **Every box is a provider** (option B): there is no hand-made box and no "Other (address only)". A provider Ward does not integrate yet cannot appear on the map.
- **Existing components are deleted**, with their history, when this ships. Projects keep name, description, schedule, report mode, channels and order.
- **Stacked layout, inside the dashboard card** (as today). No project page.
- **Names only:** the box shows the provider's name ("Google Cloud"); each row shows the product's name ("Google Cloud Run", "Secret Manager"). Never the resource name ("pack-api"): the project already says whose it is. When a product has several resources (2 Scheduler jobs), the row shows the number next to the name, plain cyan text, and the names of the resources open on click.
- **No arrows for now.**
- **Keys and encryption** are decided with the first provider (Google Cloud). **Neon "sleeping"** is decided with Neon. The base only leaves room for both (a status for "sleeping"; no credential storage yet).

## Goals

- Data model: project → connected providers (ordered) → discovered products (with their resources) → status history per product.
- A `Provider` contract in the backend: one implementation per provider, registered as a Spring bean; nothing else changes when a provider is added.
- The tick (schedule, retry, reports, "check now") runs per project as today, but asks each connected provider for its products and their status instead of GETting addresses.
- Dashboard card: one box per connected provider, in the chosen order; one row per product, with its status, the resource count when > 1, and the list of resources on click.
- Project modal: name, description, the connected providers (add from the available ones, ↑ ↓ to order, × to remove) and the schedule.
- Tests use a fake provider that lives only in the test sources.

## Non-goals

- Any real provider (Google Cloud is next), credentials, encryption of keys.
- Arrows between products.
- Hiding products from the map.
- A project page, history screens, charts.
- Migrating components into providers (they are deleted).

## Anti-goals

- A box that looks like a provider but is really a hand-typed address.
- Resource names as row titles.
- A sleeping database shown as down (red). "Sleeping" is grey and never reported as an outage.

## Approaches

1. **The base alone, then Google Cloud** (chosen by Leony). The base is built and tested with a fake provider; Google Cloud follows. Risk: the contract is designed before a real API exists and may need changes when Google Cloud arrives; accepted.
2. Base and Google Cloud in one spec, built in sequence. The contract would be shaped by a real API. Not chosen.

Note: the branch can only go to production together with the first real provider. With components deleted and no provider available, every project would be empty. Until then `feature/provider-map` is not merged.

## Model

Flyway V4 (the next free number):

- **Drops** `status_event` and `component` (in that order).
- **`project_provider`**: `id` UUID PK, `project_id` FK → project ON DELETE CASCADE, `provider` VARCHAR(30) (the provider key, e.g. `google-cloud`), `position` INT (box order, 0 = top), `created_at`. Unique (`project_id`, `provider`): a provider is connected to a project at most once.
- **`provider_product`**: `id` UUID PK, `project_provider_id` FK ON DELETE CASCADE, `product` VARCHAR(60) (a stable key chosen by the provider, e.g. `cloud-run`), `name` VARCHAR(80) (shown as is, e.g. "Google Cloud Run"), `resources` TEXT (the resource names, one per line; may be empty), `position` INT (order inside the box, given by the provider), `discovered_at`. Unique (`project_provider_id`, `product`).
- **`status_event`** (new): `id`, `product_id` FK → provider_product ON DELETE CASCADE, `status` VARCHAR(20), `occurred_at`, `detail_code` VARCHAR(80), `detail_args` VARCHAR(300). Same rule as today: a row only on a change (or the product's first status).

Products are stored (not only kept in memory) so the dashboard draws the boxes after a restart without calling any provider. Their **current status** stays in memory (`CurrentState`), as today, so a tick does not write to the database when nothing changed (Neon sleeps).

## Statuses

| Status | Shown | Meaning | Reported |
|---|---|---|---|
| `UP` | ◆ green | the provider says it is working | when it comes back from `DOWN` |
| `DOWN` | ◆ red | the provider says it is not working | when it goes down (once, as today) |
| `SLEEPING` | ◇ grey | stopped on purpose, wakes on demand (Neon) | never |
| `PRESENT` | ○ grey | exists; Ward does not read a status for this product type | never |
| `CHECKING` | ◇ cyan | connected, waiting for the first run | never |

A box can also be **unreachable**: the provider's API failed or refused access (e.g. revoked permission) on both attempts. The box shows "no access" in red with the error, its products keep their last status greyed out, and the report says the provider could not be read. It is reported once when it starts and once when it ends, like `DOWN`. (My call: an owner who loses access wants to know, and it is not the products' fault.)

## The provider contract (backend)

```java
public interface Provider {
    String key();            // stable, stored in the database: "google-cloud", "cloudflare", "neon"
    String name();           // "Google Cloud"
    Inspection inspect(ProviderConnection connection);  // one call per run: discover + status
}

public record Inspection(List<ProductReport> products) { }
public record ProductReport(String product, String name, List<String> resources,
                            ProductStatus status, String detail) { }
```

- `inspect` both **discovers** (which products exist now) and **reads status**. Products that appear are inserted; products that disappear are deleted (with their history) and leave memory; changed resources or names are updated. Writes happen only when something changed.
- An exception from `inspect` = the box is unreachable for this attempt.
- `detail` is a **message key plus arguments** (e.g. `detail.http-status` with `503`), not final text: the screens and the reports translate it into the viewer's or owner's language, as the check errors are translated today. (My call.)
- `ProviderConnection` carries the connection id, the project id and the provider key; the Google Cloud step adds what it needs (settings, credentials).
- The available providers are the `Provider` beans. `GET /api/providers` lists them (`[{type, name}]`) for the modal.

## The run (tick, "check now")

Same scheduling as today (`Schedule`, `DueProjects`, reasons `SCHEDULED`, `SAVED`, `WARMUP`, `MANUAL`, one tick at a time, Cloud Scheduler every 5 min in production). Per project:

1. Every connected provider is inspected at the same time (virtual threads), with the per-call ceiling of today (`ward.check.per-component-timeout`, renamed `ward.check.per-provider-timeout`, 20 s).
2. **Retry:** a provider that was unreachable, or reported any product `DOWN`, is inspected once more after `ward.check.retry-delay` (5 s). The second answer wins (a blip is not reported).
3. Products are synced, statuses decided (`StatusRule` now on product statuses: only `UP` ↔ `DOWN` are changes; `SLEEPING`/`PRESENT` never are), changes recorded in `status_event`.
4. One report per project, by the same `ReportPolicy`. Report lines are per product: "◆ Google Cloud Run · Google Cloud · down: revision not ready", plus a line per unreachable provider.

`MonitoredComponentCache` becomes the cache of monitored projects with their connections (reloaded on `ProjectChanged`, every 6 h as a safety net). A project with no provider has nothing to check (card: "nothing to check", as today without addresses).

## API

- `GET /api/projects`: each project has `providers: [{id, provider, name, unreachable, error, products: [{id, product, name, resources, status, detail, checkedAt}]}]` in box order, instead of `components`. `lastCheckAt`, `nextCheckAt`, `schedule`, `reportMode` stay.
- `POST /api/projects` and `PUT /api/projects/{id}`: `providers: ["google-cloud", …]` (keys) in box order, instead of `components`. An unknown key or a key connected twice = 400. Removing a provider deletes its products and history. Adding one marks the project saved (it runs on the next tick, or right away with "check now").
- `GET /api/providers`: the available providers (`[{key, name}]`).
- Unchanged: order, report mode, channels, check now, delete.

## Screens

- **Card**: as in the approved sketch (`.superpowers/brainstorm/…/map-stacked-v3.html`): project name and summary badge; one box per provider (provider name, number of products); rows with the status mark, the product name, the cyan count when there are several resources, and a short detail on the right ("HTTP 503", "ok 4 min ago", "exists", "sleeping"). Clicking a row with resources opens a small list under it with their names. A box connected but not run yet has no rows: it shows "checking…". An unreachable box: red border, "no access" and the error. Footer: "3 providers · 7 products" and the checks line.
- **Summary badge and totals** count products: `2 down`, `all up`, `checking`, `nothing to check`; `SLEEPING` and `PRESENT` count as fine (not down).
- **Legend**: up, down, sleeping, exists, checking.
- **Project modal**: the "Components" panel becomes "Providers": the connected ones as rows (↑ ↓ ×), and "+ Provider" with a list of the available ones not yet connected. While `GET /api/providers` is empty (this step, in production), the panel says that providers arrive soon and Google Cloud is the first.
- Texts in en and pt-BR, as everything else.

## Removed

`Component`, `ComponentRepository`, component DTOs, `MonitoredComponent`, the component editing in the modal (`ComponentNode`, `Arrow`), the URL rules (`error.component.*`). `HttpChecker` and `SsrfGuard` **stay** (my call): Google Cloud will likely use them to GET a Cloud Run service's health path, and they are tested.

## Testing

- A `FakeProvider` in the test sources, whose answers each test sets (products, statuses, failures, slowness).
- The current `CheckServiceTest` scenarios carry over to products: retry, down/up reports, still down sends nothing, restart during an outage, overlapping tick, check now, a failing provider does not stop others, a slow provider does not delay others. New: products appear and disappear; `SLEEPING`/`PRESENT` never report; unreachable box reported once.
- Frontend: card with boxes and rows, the count and the resource list, unreachable box, totals, modal provider list (including the empty state).

## Left to the builder

Class and component names, the JSON details, how the resource list opens (inline or popover), the exact report texts within the style above.

## Calls I made (for Leony to check)

1. One connection per provider per project.
2. Products are stored; their status stays in memory.
3. "Unreachable" provider: red box, reported once when it starts and once when it ends.
4. Retry rule: an unreachable provider, or one that reported a product down, is asked once more.
5. `SLEEPING` and `PRESENT` count as fine in the badge and totals.
6. `HttpChecker` and `SsrfGuard` are kept for Google Cloud.
7. A product's `detail` is a message key with arguments, translated on screen and in the report.
