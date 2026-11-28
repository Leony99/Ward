# Ward

Ward watches applications. You sign in with GitHub or Google, see your projects as cards and, inside each card, one box per provider the project runs on (e.g. Cloudflare, Google Cloud, Neon) with the products Ward finds in it through the provider's API (Cloudflare Workers, Google Cloud Run, Neon Postgres…), each with its status. Each project chooses when it is checked (every 15 min to 12 h, or at fixed times of day) and gets a report through its channels (e-mail, Discord; WhatsApp soon): only when something goes down or comes back up, or after every check.

What sets it apart from tools like UptimeRobot is showing the **architecture**, not just "is it up?".

The screens and the reports speak **English and Brazilian Portuguese**: the browser language decides on the first visit, a PT | EN switch changes it, and the choice is saved in the account. The code, the database, the API and these documents are in English.

> Under construction: MVP. Design in [docs/superpowers/specs/2026-11-19-ward-mvp-design.md](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) and plan in [docs/superpowers/plans/2026-11-19-ward-mvp.md](docs/superpowers/plans/2026-11-19-ward-mvp.md) (both written in Portuguese, before the project moved to English). The move to English and the two languages: [design](docs/superpowers/specs/2026-11-19-english-i18n-design.md) and [plan](docs/superpowers/plans/2026-11-19-english-i18n.md). Check schedules and reports: [design](docs/superpowers/specs/2026-11-21-check-schedules-design.md) and [plan](docs/superpowers/plans/2026-11-21-check-schedules.md). Phase 2, the provider map (on the `feature/provider-map` branch): [design](docs/superpowers/specs/2026-11-24-provider-map-design.md) and [plan](docs/superpowers/plans/2026-11-24-provider-map.md). The first provider, Google Cloud (a read-only service account key, Cloud Asset Inventory, Cloud Run and Scheduler statuses): [design](docs/superpowers/specs/2026-11-24-google-cloud-provider-design.md) and [plan](docs/superpowers/plans/2026-11-24-google-cloud-provider.md). One status rule for every provider (green, yellow, red) and the second provider, Cloudflare: [design](docs/superpowers/specs/2026-11-26-status-rule-and-cloudflare-design.md) and [plan](docs/superpowers/plans/2026-11-26-status-rule-and-cloudflare.md). The third, Neon, connected directly to the database, the connection forms and the Providers page: [design](docs/superpowers/specs/2026-11-27-neon-and-providers-page-design.md) and [plan](docs/superpowers/plans/2026-11-27-neon-and-providers-page.md).

## Contents

- [How to use Ward](#how-to-use-ward)
- [How a provider is checked](#how-a-provider-is-checked)
- [When a check runs](#when-a-check-runs)
- [Stack](#stack)
- [Structure](#structure)
- [Languages](#languages)
- [How to run](#how-to-run)
- [Tests](#tests)
- [Docker image](#docker-image)
- [CI/CD](#cicd)
- [Production](#production)
- [Documents](#documents)

## How to use Ward

The same five steps are on the **How Ward works** page (`/how-it-works`).

1. **A read-only key** in each provider the project uses: a key that can only read (Google Cloud, Cloudflare) or a
   database user that can only read (Neon). Ward refuses one that can change anything. Steps: **How to get a key**
   (`/how-to-get-a-key`).
2. **The project:** Projects → + New project — a name, a description and when to check (every 15 min, 30 min, 1, 2, 6
   or 12 hours, or up to 6 times a day).
3. **The providers:** + Provider → paste the key → Check key. Google Cloud finds the products by itself; Cloudflare lists
   the account's resources to tick the project's ones; Neon takes the connection string.
4. **The report:** ⋯ → Notifications (e-mail, Discord webhook, Send test); in the project, Report: only on a change, or
   after every scheduled check.
5. **The card:** one box per provider — green up, yellow warning, red down, "no access"; with a problem the product's
   name shows, and clicking the box shows the warning. ↻ checks now; the totals at the top count providers.

## How a provider is checked

Ward answers one question for each product a project uses at a provider: **can the project work normally right now
because of it?** It does not matter whether the product is reserved for the project (a Cloud Run service) or shared by
everyone (Cloud Storage, Artifact Registry): the app depends on it, so it has a status. The same rule for every
provider ([status rule](docs/superpowers/specs/2026-11-26-status-rule-and-cloudflare-design.md); the layers:
[two-layer check](docs/superpowers/specs/2026-11-25-two-layer-check-design.md)):

| Status | Colour | Means |
|---|---|---|
| `UP` | green | everything is fine — including a product Ward has nothing of its own to read for: it exists and nothing stops it |
| `WARNING` | yellow | there is a warning, but it still works |
| `DOWN` | red | anything that keeps the project from working normally |

```
connect the key ─► inventory: which products the project uses (a resource of it, or its API turned on), and where
                        │
each check ──────► layer 1 · the provider: an incident on its public status page, for this product, in one of its regions?
                        │      outage or disruption ─► red ("incident at the provider: …"), layer 2 not read
                        │      only informative     ─► yellow ("notice from the provider: …"), unless layer 2 finds worse
                        ▼
                   layer 2 · the project, with the read-only key (Google: only the inventory):
                        │      billing off ─► every product red ("billing is off")
                        │      with a state: each resource's state ─► failed, stopped, paused = red;
                        │                    being created, updated, under maintenance = yellow ("pack-db is MAINTENANCE")
                        │      no state: exists + no incident + billing on
                        ▼
                     green
```

| Step | Where it comes from | Red | Yellow |
|---|---|---|---|
| Inventory | the provider's API, with the read-only key (Google: Cloud Asset Inventory — a resource of the product, or its API turned on) | — (it only says which products to check, and where) | — |
| Layer 1: the provider | the provider's **public status page**, no key (Google: `status.cloud.google.com/incidents.json`) | an open incident of impact *disruption* or *outage* on the product, in the same region as a resource, global, or any region for a multi-region resource (`US`, `EU`) | an open *informative* incident there |
| Layer 2: the project | Google: the inventory itself (each resource's `state`), with the read-only key | billing off (every product); a product **with a state** whose resource failed, stopped or was paused (even on purpose) | a resource being created, updated or under maintenance |

- **Errors in the app's own code never count** (Leony's rule for every provider): an exception in its code, a failing
  build. When such an error keeps a new revision from getting ready, Ward shows the revision, not the code.
- **Two kinds of product in layer 2 (Google):** a product **with a state** (about 50: Cloud SQL, VMs, GKE,
  Memorystore, Spanner, AlloyDB, Scheduler, Functions…) has a table in the catalog of the values its resources' `state`
  can take and the colour of each; the worst resource decides. A product **without a state** (Storage, Secret Manager,
  Cloud Run services, APIs you only call…) is **green** while it exists, its provider has no incident on it and billing
  is on. A state no table lists, or a type the catalog does not know, follows the word rule (`StateWords`): failed,
  error, stopped, paused = red; creating, updating, maintenance = yellow; anything else = green. The inventory can take a
  few minutes to show a change.
- **The order matters:** layer 1 comes first, and a product red there is not read in layer 2. The row says which layer
  failed, because a provider incident and a project problem call for different actions.
- **The status page does not answer:** layer 1 is skipped for that check (and logged), keeping its last answer; a
  status page down never turns projects red. It is read at most once a minute, shared by every project.
- **History and reports:** every change of colour is recorded and, in the `CHANGES` mode, reported (a warning and its
  end too); only red counts as downtime ("was down for …").
- **Cloudflare** follows exactly the same pattern (layer 1 the status page; layer 2 with a state or without). Only how a
  product is found differs: Cloudflare has no inventory and its token reaches the whole account (often several sites),
  so when the key is connected the person **ticks the resources the project uses** — from each product's own list
  (zones, Workers, Pages projects, R2 buckets, Tunnels, health checks…) — and Ward checks only those. A ticked zone also
  brings what every zone has (DNS, CDN/Cache, WAF, Rules…) and what its settings turn on (Argo, Always Online,
  WebSockets…). Every component of `cloudflarestatus.com` that is a product is in `cloudflare.json` (about 75), or under
  `notDetectable` with why (the dashboard, the blog, public services such as 1.1.1.1). A ticked resource that no longer
  exists is red. Only `Zone Read` is required in the token; each product's own Read permission is optional (without it,
  the product just does not show).

  | Step | Red | Yellow |
  |---|---|---|
  | Layer 1: `cloudflarestatus.com` (product components only; data centres ignored) | the product's component in partial or major outage, or an open incident of impact major / critical on it | degraded performance, maintenance, or an incident of impact minor |
  | Layer 2: with a state (a zone, a Tunnel, a Pages project's last deployment, a certificate, a health check, a custom hostname, a Logpush job…) | a resource failed, down, moved, expired, or off (even on purpose) | being created, pending, degraded |
  | Layer 2: no state (Workers, R2, KV, D1, Queues, Durable Objects…) | — (green while they exist) | — |

- **Neon** has no read-only API key, so Ward connects **directly to the database** with a Postgres user that can only
  read, created with SQL (`CREATE ROLE ward_reader …`). The person pastes a connection string; Ward connects only to
  `*.neon.tech` (port 5432), builds its own connection from it (verified TLS, short timeouts, read-only; every pasted
  parameter ignored) and refuses a user that can write, naming what it can do. Connecting wakes a sleeping database:
  the project's schedule says how often. **The same pattern as Google and Cloudflare**, with the products found in the
  database itself: the database ("Neon Postgres") always; Neon Auth when it has the `neon_auth` schema; the Data API
  when it has the `pg_session_jwt` extension. Every component of `neonstatus.com` is in `catalog/neon.json` or under
  `notDetectable` with why (Object Storage, Functions and AI Gateway do not live in the database; console, API and
  branch operations manage Neon).

  | Step | Red | Yellow |
  |---|---|---|
  | Layer 1: `neonstatus.com` (status.io), each product's component in the database's region | partial or full service disruption (for the database, Ward does not connect) | maintenance, degraded performance, a security event |
  | Layer 2: the database, **with a state** — its connection | `unreachable` (timeout, database off, Neon's error) or `quota-exceeded`, with Neon's words | — |
  | Layer 2: Neon Auth, Data API, **no state** | — (green while the database has them) | — |

  A wrong password or a removed user is Ward losing access (the box says "no access"), not the project breaking.
  Nothing else is read: no size against the limit, no Flyway version.
- **Every product, as data:** the products Ward knows are data files, `backend/src/main/resources/catalog/`
  (`google-cloud.json`, `cloudflare.json`): for each, the name on the row, its name on the status page, how the
  inventory finds it and what layer 2 checks. A new product is a new entry, not new code; a test checks every
  status-page name against a copy of Google's and Cloudflare's own lists. **Google: every product of its status page
  (238)** is in the catalog — about 190 a project can use, found by a resource in the inventory or by its API turned on
  (products you only call: Translation, Gemini, Vision…) — or listed under `notDetectable` with why no project shows it
  (the console, Cloud Shell, separate services such as Looker Studio); a test checks none is left out. A product found
  only through an API every project has on by default (Logging, Monitoring, BigQuery, Storage…) is background. Wider
  titles of the status page ("Operations", "Google Cloud Networking") also count for the products they cover. A type
  the catalog does not know still shows, named after its type.
- **App or background:** a product is **background** only when **every** resource of it is the provider's own —
  what Google creates by itself (the build bucket `…_cloudbuild`, `cloud-run-source-deploy`, the `default` network and
  its `default-allow-…` rules, the `_Default` / `_Required` log buckets, the default compute service account, anything
  labelled `goog-managed-by`). Never by its type alone: a network, a log sink or a service account the person made is
  part of the app (Leony's rule). Ward still watches background products, but **they never turn a project red**: at
  worst yellow, with the reason.
- **The card:** each provider's box shows only the provider — its name and its colour (green up, yellow warning, red
  down). Products never show as rows: only when one is down or has a warning does its name appear, on one line (red or
  yellow). Clicking the box itself (it lights up under the pointer) opens it with each of those products' warning or reason and resources
  (background ones marked); a second click closes it again. A box all up has nothing to open.
- **Connection forms:** every provider says how Ward connects — **status page only**, **read-only key** (Google Cloud,
  Cloudflare) or **direct connection** (Neon) — and the key guide words itself by it.
- **Today:** Google Cloud, Cloudflare and Neon.
- **On the screen:** in the side menu's **How** group, **How Ward works** (`/how-it-works`) explains the same,
  **Providers** (`/providers`) has a tab per provider; the chosen one shows its connection form, status page and, product
  by product, what layer 1 follows and what layer 2 checks, with a search over its products (from the backend's
  catalog, so a new provider shows up by itself), and **How to get a
  key** (`/how-to-get-a-key`) shows how to create each provider's read-only key or user, in its console or with its
  CLI.

## When a check runs

- **The timer:** in production, Cloud Scheduler calls `POST /internal/check` every 5 minutes (locally, Ward ticks itself
  every minute); each tick runs the projects whose time has come. ↻ on the card runs one project right away.
- **All at once:** the due projects run at the same time (virtual threads), and inside a project every provider too,
  each with a time limit.
- **A second try:** a provider that fails or reports a product down is asked once more after 5 s
  (`ward.check.retry-delay`); two failures in a row make it down.
- **Only changes recorded:** the current status lives in memory; `status_event` keeps only the changes.
- **The report:** a change always goes out; a product that stays down is not reported again; saving, a restart and ↻
  send a report only on a change (`ReportPolicy`).
- **What each provider covers:** Google Cloud — every product in the project's inventory; Cloudflare — only the ticked
  resources; Neon — the database. The table is on the How Ward works page and in the
  [backend README](backend/README.md).

## Stack

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (Web MVC, Security, OAuth2 Client, Data JPA, Validation, Session JDBC, Actuator) |
| Database | PostgreSQL 18 (Neon in production), migrations with Flyway |
| Backend tests | JUnit, Mockito, MockMvc, Testcontainers, MockWebServer |
| Frontend | React 19, Vite, TypeScript, TanStack Router and Query, Tailwind 4, Motion, react-i18next |
| Frontend tests | Vitest, Testing Library |
| Production | A single service on Google Cloud Run (`us-central1`), ticked every 5 min by Cloud Scheduler, Neon (`us-east-2`) → [google-cloud/README.md](google-cloud/README.md) |

## Structure

```
Ward/
├── README.md           this file
├── TOOLS.md            external tools (Docker Desktop, gcloud, Python for the diagrams)
├── Dockerfile          the single image: screens + API in one jar
├── .github/workflows/  CI/CD (tests, CodeQL, image and Trivy, deploy)
├── google-cloud/       production: setup.sh (everything created on Google Cloud) → google-cloud/README.md
├── backend/            API, sign-in, checks and alerts (Spring Boot) → backend/README.md
├── frontend/           the screens: sign-in and dashboard (React + Vite) → frontend/README.md
└── docs/               design, plan, visual sketch and the shared base of the diagram generators
```

## Languages

| What | Language | Where the texts live |
|---|---|---|
| Code, comments, database, API, configuration, docs | English | — |
| Screens | the person's: `pt-BR` or `en` | `frontend/src/i18n/en.json` and `pt-BR.json` |
| API error messages | the screen's (`Accept-Language` header) | `backend/src/main/resources/messages.properties` and `messages_pt_BR.properties` |
| Alerts (e-mail, Discord) | the one the project owner saved (`users.locale`; none = English) | the same `messages*.properties` |

Any Portuguese browser (`pt`, `pt-PT`, `pt-BR`) gets `pt-BR`; any other language gets English. Adding a language = one new JSON file on the screen and one new `messages_<language>.properties` in the backend.

## How to run

Requirements: Java 21 or newer, Node 22 or newer and Docker Desktop.

```bash
# terminal 1: database and backend
cd backend
cp .env.example .env          # and change the values
docker compose up -d db       # database on port 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local

# terminal 2: screens
cd frontend
npm install
npm run dev                   # http://localhost:5173
```

To turn the database off without losing the data: `docker compose stop`.

## Tests

```bash
cd backend
./mvnw test
```

The tests start a disposable PostgreSQL in Docker (Testcontainers), so Docker Desktop must be running. They do not use `.env`.

```bash
cd frontend
npm test
```

## Docker image

In production, Ward is **a single container**: the screens' build goes inside the Spring Boot jar, which serves the screens and the API on the same address (no CORS, and the session cookie on the same domain).

```bash
docker build -t ward .        # from the project root
```

The [Dockerfile](Dockerfile) has three stages:

1. **frontend** (Node): `npm ci` and `npm run build` → `dist/`;
2. **backend** (Maven): copies `dist/` into `src/main/resources/static` and builds the jar;
3. **final** (Java 21, Alpine): only the jar, with a user without privileges.

Each base image is pinned to its digest (`@sha256:…`), not only to its tag, which can be moved to other contents.

The copy into `static/` only happens inside the build: in the project, `frontend/` and `backend/` stay separate, and `backend/src/main/resources/static/` stays empty (it is in `.gitignore`). Development does not change: Vite on 5173, Spring on 8080.

## CI/CD

[.github/workflows/ci-cd.yml](.github/workflows/ci-cd.yml), on every push and pull request to `main`:

| Job | What it does |
|---|---|
| `backend` | `./mvnw test` (Testcontainers uses the Docker of GitHub's machine) |
| `frontend` | `npm run typecheck`, `npm test` and `npm run build` |
| `codeql` | Security analysis of the Java and the TypeScript (`security-extended`). Skipped while the repository is private: CodeQL on private repositories needs GitHub Advanced Security (paid) |
| `docker` | Builds the image and runs Trivy (fails on critical and high vulnerabilities that already have a fix) |
| `deploy` | Only on push to `main`, after the jobs above: pushes **the image Trivy checked** (handed over by `docker`, not built again), tagged with the commit, and swaps it on Cloud Run. Signs in to Google Cloud without a stored key (Workload Identity Federation, trusting this repository by its id). Skipped until production exists |

Third-party actions are pinned to the commit SHA. The Maven wrapper checks the SHA-256 of the Maven it downloads (`distributionSha256Sum`). What protects Ward and the keys it keeps: [backend/README.md#security](backend/README.md#security).

## Production

```
Browser ─────────────► Cloud Run: ward (screens + API) ──► Neon (PostgreSQL)
Cloud Scheduler ──┘      us-central1, 1 instance            AWS us-east-2
(POST /internal/check every 5 min)
```

A Google Cloud project of its own, apart from Pack's, so the watcher does not fall together with what it watches. A Cloud Scheduler job ticks Ward every 5 minutes (Cloud Run freezes the CPU between requests, so Ward cannot keep time by itself), and each tick runs the projects whose time has come. Costs: a budget of 1 with e-mail alerts. Everything created there is in [google-cloud/setup.sh](google-cloud/setup.sh); the why, the costs and the step by step are in [google-cloud/README.md](google-cloud/README.md).

## Documents

| Document | Content |
|---|---|
| [Backend](backend/README.md) | API, sign-in, ticks, schedules, reports, languages, routes and database |
| [Frontend](frontend/README.md) | Screens, how they talk to the API, languages and the look |
| [Production](google-cloud/README.md) | Google Cloud and Neon: architecture, setup.sh steps, deploys and costs |
| [External tools](TOOLS.md) | Docker Desktop, gcloud and Python (diagrams): what they are for, install, use and remove |
| [MVP design](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) | What the MVP does and why (in Portuguese) |
| [MVP plan](docs/superpowers/plans/2026-11-19-ward-mvp.md) | The implementation tasks (in Portuguese) |
| [English and languages design](docs/superpowers/specs/2026-11-19-english-i18n-design.md) | The move to English and the bilingual screens and alerts |
| [English and languages plan](docs/superpowers/plans/2026-11-19-english-i18n.md) | Its tasks |
| [Check schedules design](docs/superpowers/specs/2026-11-21-check-schedules-design.md) | Per-project schedules, the retry and the reports |
| [Check schedules plan](docs/superpowers/plans/2026-11-21-check-schedules.md) | Its tasks |
| [Provider map design](docs/superpowers/specs/2026-11-24-provider-map-design.md) | One box per provider, one row per product |
| [Google Cloud provider design](docs/superpowers/specs/2026-11-24-google-cloud-provider-design.md) | The read-only key, the inventory and the statuses |
| [Status rule and Cloudflare design](docs/superpowers/specs/2026-11-26-status-rule-and-cloudflare-design.md) | Green, yellow and red for every provider; the Cloudflare provider and the resources ticked per project |
| [Neon and Providers page design](docs/superpowers/specs/2026-11-27-neon-and-providers-page-design.md) | Neon connected directly (a read-only Postgres user), the connection forms and the Providers page |
| [Neon and Providers page plan](docs/superpowers/plans/2026-11-27-neon-and-providers-page.md) | Its tasks |
| [Two-layer check design](docs/superpowers/specs/2026-11-25-two-layer-check-design.md) | How a provider is checked: its status page, then the project |
| [Visual sketch](docs/sketch/ward-sketch.html) | The approved screens (open in the browser; drawn in Portuguese, before the languages) |

**Diagrams** (generated by the scripts in `*/docs/generators`, from the code; to update them, see [TOOLS.md](TOOLS.md#python-only-for-the-diagrams)):

| Diagram | Backend | Frontend |
|---|---|---|
| Folder structure | [folder-structure.svg](backend/docs/folder-structure.svg) | [folder-structure.svg](frontend/docs/folder-structure.svg) |
| Code flow | [flow.svg](backend/docs/flow.svg): one tick, from the Scheduler call to the Discord report | [flow.svg](frontend/docs/flow.svg): creating a project, from the click to the card |
| Routes | [routes.svg](backend/docs/routes.svg) | [routes.svg](frontend/docs/routes.svg) |
| Database (ERD) | [erd.svg](backend/docs/erd.svg) | — |
| Packages and classes | [package-structure.svg](backend/docs/package-structure.svg) | — |

Production: [google-cloud/docs/production.svg](google-cloud/docs/production.svg), the pieces on Google Cloud and Neon and what goes between them.
