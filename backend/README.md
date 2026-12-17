# Ward: backend

Ward's API, in Java 21 + Spring Boot 4.1: sign-in, projects, the checks of each project's providers, the history and
the reports. In production this same app serves the screens (the frontend's build goes inside the jar).

| | |
|---|---|
| Base | Spring Boot 4.1 (Web MVC, Security, OAuth2 Client, Data JPA, Validation, Session JDBC, Actuator), virtual threads |
| Database | PostgreSQL 18 (Neon in production), Flyway migrations, Hibernate only validates |
| Tests | JUnit, Mockito, MockMvc, Testcontainers, MockWebServer |

## How to run and test

```bash
cp .env.example .env          # the template explains each value
docker compose up -d db       # PostgreSQL on port 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
./mvnw test                   # a disposable PostgreSQL in Docker; does not use .env
```

The `local` profile ticks Ward every minute and allows the session cookie over http. In production Cloud Scheduler
ticks it every 5 minutes ([production](../google-cloud/README.md)).

| Variable | What for |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | The database |
| `GITHUB_CLIENT_*`, `GOOGLE_CLIENT_*` | Sign-in with GitHub and Google (callback `http://localhost:5173/login/oauth2/code/{github\|google}`) |
| `WARD_ALLOWED_EMAILS` | Who may sign in (e-mails or `@domain.com`); empty = nobody |
| `WARD_MASTER_KEY` | AES key in Base64 that encrypts the stored keys and alert targets (`openssl rand -base64 32`) |
| `WARD_INTERNAL_KEY` | Opens `POST /internal/check` locally (32+ characters); in production only the scheduler's Google token does |
| `RESEND_API_KEY`, `WARD_EMAIL_SENDER` | E-mail reports (empty key = e-mail off) |
| `WARD_DASHBOARD_URL` | The link at the end of every report |

## How it works

**A check, per product, in two layers** — the same for every provider:

| Step | Where it comes from | Red | Yellow |
|---|---|---|---|
| Finding the products | the provider's API, with the read-only key | — | — |
| Layer 1: the provider | its public status page, no key | an outage on the product, in its region | a degraded service, maintenance, an informative incident |
| Layer 2: the project | the read-only key | a resource failed, stopped or paused (even on purpose); Google's billing off | a resource being created, updated or in maintenance |

A product with nothing of its own to read is green while it exists. What the provider created by itself (Google's
build bucket, the default network…) is **background**: never red, at most yellow.

| Provider | Key | How the products are found | Layer 2 reads |
|---|---|---|---|
| Google Cloud (`provider/google`) | a service account JSON key, roles Cloud Asset Viewer and Browser only | Cloud Asset Inventory: a resource of the product, or its API turned on | each resource's `state` in the inventory; billing |
| Cloudflare (`provider/cloudflare`) | a custom API token, one account, Read permissions only | the resources the person ticks (the token reaches the whole account) | each ticked resource's state from its product's list |
| Neon (`provider/neon`) | a direct connection string for a read-only Postgres user (Neon's API keys cannot be read-only) | in the database: the database, Neon Auth, the Data API | the connection |

Every product of each status page is in a catalog file, `src/main/resources/catalog/<provider>.json` (how it is
found, its states, or `notDetectable` with why); a test compares it with the provider's own list. **A new provider = a
new package with a `Provider` bean + its catalog**; nothing else changes.

**A tick** (`check/CheckService`): runs the projects whose time has come (every 15 min to 12 h, or 1 to 6 fixed times a
day, in the project's time zone), all at once, each provider with a 20 s ceiling and one more try after 5 s; keeps the
status **in memory** and writes only the changes (`status_event`). "Check now" runs one project right away.

**A report** (`alert/`), one per project and run, on its channels (e-mail through Resend, a Discord webhook), in the
owner's language. `CHANGES` (default) sends when something goes down, comes back or gets a warning; `ALWAYS` also after
every scheduled check. Like the dashboard, one line per provider and, indented, the products with news:

```
Shop — 1 warning · check of 17:00

⚠ Cloudflare
    Cloudflare Workers · notice from the provider: Workers: degraded performance
✓ Google Cloud

Dashboard: https://…
```

**Sign-in:** GitHub or Google (OAuth2), a verified e-mail on the allowed list; the session lives in PostgreSQL for 7
days. Every write needs the CSRF header. What protects each step: [SECURITY.md](../docs/SECURITY.md).

**Languages:** the texts live in `messages.properties` and `messages_pt_BR.properties`; errors in the request's
language, reports in the owner's saved one. Errors are `ProblemDetail`, with a message key.

## Care

- **One instance only:** the status lives in memory (writing on every tick would keep Neon awake and spend its hours).
- **Do not wake Neon:** a tick touches the database only on a change; Hikari closes idle connections after 1 min;
  expired sessions are cleaned once a day; the full `/actuator/health` needs a login.
- **Migrations are never edited:** Flyway checks each applied file's checksum (a changed comment stops production
  from starting). A change is a new `V<n>__….sql`.
- **Every text in both languages** (both `messages*.properties`), with a pt-BR test for each surface.
- **Tests and a running backend** share `target/`: stop the backend (also its forked `java.exe`) before
  `./mvnw clean test`. Docker Desktop must be open.

## Diagrams

In [`docs/backend/`](../docs/backend/), generated from the code:

| Diagram | What it shows |
|---|---|
| [folder-structure.svg](../docs/backend/folder-structure.svg) | The folders and what each one holds |
| [package-structure.svg](../docs/backend/package-structure.svg) | The packages, their classes and who uses whom |
| [flow.svg](../docs/backend/flow.svg) | The code of one tick, step by step, up to the Discord report |
| [routes.svg](../docs/backend/routes.svg) | Each route: file, what it does, login and data |
| [erd.svg](../docs/backend/erd.svg) | The tables, columns and relations |
