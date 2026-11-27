# Neon (direct connection) and the Providers page

Date: 2026-11-27 · Branch: `feature/more-providers` · Part 3 of the branch (Parts 1 and 2: the status rule and
Cloudflare, [spec](2026-11-26-status-rule-and-cloudflare-design.md)).

## Intent

Ward gets its third provider, **Neon** (the Pack's database). Neon's API key cannot be made read-only, so Ward does not
use it: it reads Neon's **public status page** (layer 1) and **connects to the database itself** with a Postgres user
that can only read (layer 2). Connecting wakes a sleeping database; Leony accepted that (2026-11-27): how often it
happens is the project's own check schedule.

Leony also fixed that providers come in three **connection forms**, kept from now on:

| Form | Example | What Ward reads |
|---|---|---|
| status page only | any provider, no key | layer 1 |
| read-only key | Google Cloud, Cloudflare | layers 1 and 2 through the provider's API |
| direct connection | Neon | layer 1, and layer 2 by connecting to the resource itself |

And a new **Providers** page in the menu shows, for every provider Ward knows, its connection form and what Ward
watches: which status-page component (layer 1) and which checks (layer 2), product by product.

## Goals / non-goals / anti-goals

- Goals: the connection form in the provider contract and on screen; the Neon provider (validation, layer 1, layer 2);
  Neon's "How to get a key" instructions; the Providers page, fed by the backend so a new provider shows up by itself.
- Non-goals: Neon's API (compute hours, "sleeping"); a schedule of its own for the database (Leony: it follows the
  project's); other databases (Supabase, plain Postgres) — the direct-connection form makes them cheap later.
- Anti-goals: a connection that can write being accepted; Ward connecting anywhere but Neon (it must not become a way to
  reach other servers); the connection string or its password in a log, a problem, an exception or a screen; a failed
  migration of the app turning the row red (it is the app's code: never counts).

## Part 3a — the connection form

- `Provider` gains `ConnectionForm connectionForm()`: `STATUS_PAGE` (default), `READ_ONLY_KEY`, `DIRECT`.
  `needsCredentials()` becomes derived (`connectionForm() != STATUS_PAGE`) and stops being overridden. Google and
  Cloudflare answer `READ_ONLY_KEY`.
- `GET /api/providers` returns it (`connectionForm`), next to `needsCredentials` and `choosesResources`.
- The key guide in the project window words itself by form: a key ("Paste the key", "Check key") or a connection
  ("Paste the connection string", "Check connection").

## Part 3b — Neon

Key `neon`, name "Neon", form `DIRECT`, no resources to tick (a connection string names one database).

### The connection string and its validation

The person creates, **in Neon's SQL Editor**, a user only for Ward (SQL, not the console's Roles page: roles made in the
console join `neon_superuser`, as far as Neon's docs say — the real test confirms):

```sql
CREATE ROLE ward_reader WITH LOGIN PASSWORD '<long password, letters and numbers>';
GRANT SELECT ON flyway_schema_history TO ward_reader;   -- only if the app uses Flyway
```

and pastes `postgresql://ward_reader:<password>@<host>/<database>` (from Neon's "Connect" dialog, direct or pooled
host). `validate`, in order, each failure a named problem:

1. it is a `postgres://` or `postgresql://` URL with user, password, host and database → else `key.neon-not-a-connection`;
2. the host ends in `.neon.tech` and the port is absent or 5432 → else `key.neon-not-neon` (Ward connects nowhere else);
3. Ward builds **its own** JDBC URL from host, port and database only — every query parameter of the pasted string is
   ignored (pgjdbc parameters such as `socketFactory` can run code) — with TLS that verifies the certificate
   (`sslmode=verify-full`, Java's trust store) and short timeouts (connect 10 s, login 10 s, socket 15 s), the
   session read-only;
4. it connects → wrong user or password: `key.neon-refused`; anything else (host unknown, timeout, Neon's own error):
   `key.neon-unreachable` with Neon's message (never the string);
5. the user cannot write → else `key.neon-can-write` naming what it can do: superuser, `CREATEROLE`, `CREATEDB`,
   `BYPASSRLS`, member of `neon_superuser`, `CREATE` on the database or on a schema, or `INSERT` / `UPDATE` / `DELETE` /
   `TRUNCATE` on a table (the first one found).

Account shown: `{database} · {user} · {region}` (e.g. `neondb · ward_reader · sa-east-1`). The region comes from the
host: `ep-….{region}.aws.neon.tech` (`-pooler` allowed); Azure hosts give `azure-{region}`.

### Layer 1 — neonstatus.com (status.io)

`https://api.status.io/1.0/status/6878fc85709daa75be6c7e3c` (the page id of neonstatus.com), no key, cached 1 minute;
if it fails, layer 1 is skipped. Ward reads the component **Database Connectivity**, in the container of the
database's region (`AWS sa-east-1`, matched ignoring case and `-`/space). Status codes:

| status.io | Ward |
|---|---|
| 100 Operational | nothing |
| 200 Planned Maintenance, 300 Degraded Performance, 600 Security Event | WARNING `detail.provider-notice` "Database Connectivity (AWS sa-east-1): Degraded Performance" |
| 400 Partial Service Disruption, 500 Service Disruption | DOWN `detail.provider-incident` (layer 2 is not read) |

A region without a container is skipped (no layer 1 for it).

### Layer 2 — the database

One product, `postgres`, "Neon Postgres", resource = the database name. On each run (the project's schedule):

| Finding | Status |
|---|---|
| cannot connect: timeout, host gone, endpoint disabled, Neon's own error | DOWN `detail.neon-unreachable` (Neon's message) |
| Neon refuses because a quota ran out (compute time, data transfer: its message says "exceeded") | DOWN `detail.neon-quota` (Neon's message) |
| the database is at its size limit (writes fail) | DOWN `detail.neon-full` |
| the database is ≥ 80 % of its size limit | WARNING `detail.neon-close` |
| otherwise | UP, detail `detail.neon-ok` "Flyway 12 · 42 MB" (or `detail.neon-size` "42 MB" without Flyway) |

- **Wrong password or user removed** is Ward losing access, not the project breaking: the provider is unreadable (the
  box's red "no access" with `detail.neon-refused`), like a Google key that stopped working.
- Size: `sum(pg_database_size(datname))` over the branch's databases; the limit is Neon's own setting
  `neon.max_cluster_size` (MB) read with `current_setting('neon.max_cluster_size', true)`; missing or `-1` → no
  size check. *(To confirm on the real database.)*
- Flyway: the newest successful row of `flyway_schema_history` (`version`); no table or no permission → no version.
  A failed migration never changes the status.
- Queries run with a 5 s statement timeout, in a read-only transaction.

### Screens

- "+ Provider" and "How to get a key" offer Neon ("soon" goes away). The Neon steps: open the project in Neon's
  console → SQL Editor, on the database the app uses → run the SQL above (shown as a code block, with a note on the
  password) → Connect → copy the host → paste `postgresql://ward_reader:<password>@<host>/<database>` here. No CLI
  column; no file input.

## Part 3c — the Providers page

- Route `/providers`, menu item "Providers" in the "How it works" group, between "How it works" and "How to get a key";
  a thin icon in the menu's style (stacked layers).
- One section per provider from `GET /api/providers`: the name, its connection form, a link to its status page, then a
  table — product · layer 1 (the status-page component it follows) · layer 2 (each check, with its colour: a red or
  yellow mark and the sentence; "exists in the inventory = up" when the product has no state of its own). Checks that
  apply to every product (Google: billing off) sit above the table.
- The backend is the source: `Provider.catalog()` returns `Catalog(String statusPage, List<Check> everyProduct,
  List<CatalogProduct> products)`, `CatalogProduct(String name, String statusComponent, List<Check> checks)`,
  `Check(ProductStatus status, String code)`; the codes are message keys under `catalog.` translated by the frontend.
  `GET /api/providers` returns it with each provider. Google lists its products from `GoogleProducts`, Cloudflare from
  `CloudflareProducts`, each with the checks its code really makes; Neon its one product.

## Documentation

Main README (the provider table gets Neon and the connection forms; the Providers page), backend README (Neon provider
section, the connection form, `/api/providers` shape), frontend README (Providers page, menu); package, folder and
route diagrams regenerated.

## Left to the builder

The exact SQL of the "can write" check; message wording (English and Portuguese); the menu icon's drawing (thin, like
the others); test layout — the Neon provider is tested against a real Postgres (Testcontainers `postgres:18`) through
a connector that the test points at the container, and the status page against MockWebServer.
