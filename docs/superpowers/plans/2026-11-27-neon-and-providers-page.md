# Neon (direct connection) and the Providers page — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The connection form in the provider contract, a Neon provider (status page + direct read-only connection), and a Providers page that lists what Ward watches per provider and layer.

**Architecture:** `ConnectionForm` and `Catalog` join the `Provider` interface and `GET /api/providers`. `provider/neon/` sits beside `google/` and `cloudflare/`: `NeonAddress` (parses and polices the connection string), `NeonStatusPage` (status.io, layer 1), `NeonConnector` (opens the JDBC connection; the test one points at a Testcontainers Postgres) and `NeonProvider`. The frontend words the key guide by form, gets Neon's steps and a `/providers` page fed by the catalog.

**Tech Stack:** Java 21, Spring Boot 4.1, pgjdbc, Jackson 3, JUnit 6 + AssertJ, MockWebServer, Testcontainers `postgres:18`; React 19, TanStack Router/Query, Tailwind 4, Vitest + Testing Library, i18next.

**Spec:** [docs/superpowers/specs/2026-11-27-neon-and-providers-page-design.md](../specs/2026-11-27-neon-and-providers-page-design.md)

## Global Constraints

- Statuses as in Part 1: `UP`, `WARNING`, `DOWN`; the app's own code never counts (a failed migration included).
- Neon: Ward connects only to `*.neon.tech`, port 5432; builds its own JDBC URL (host, port, database), ignoring every query parameter of the pasted string; `sslmode=verify-full` with `sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`; connect/login 10 s, socket 15 s, statement 5 s; read-only session.
- The connection string and its password never reach a log, a `Detail`, an exception message or a response.
- A user that can write is refused, naming what it can do.
- Wrong password / removed user = the provider unreadable (box "no access"), not a red product.
- Neon follows the project's check schedule; nothing of its own.
- Code, comments, docs and message keys in English; user texts in `messages*.properties` and `en.json` + `pt-BR.json`.
- Docs (READMEs, `.svg` diagrams from `docs/generators`) updated in the same task as the code they describe.
- Checks: backend `./mvnw -q test`; frontend `npm test`, `./node_modules/.bin/tsc -b`, `npm run lint`.
- Git: branch `feature/more-providers`; **one commit for Part 3**, after Task 7 (ask Leony first); never push.
- Execution: in this session, task by task.

## Review Focus

1. A pasted string with `?socketFactory=…&sslmode=disable` must connect with Ward's own parameters only (verify-full, no socket factory).
2. `postgresql://u:p@evil.example.com/db`, `…@ep-x.neon.tech.evil.com/db` and `…@ep-x.sa-east-1.aws.neon.tech:6543/db` must be refused before any connection.
3. A role that can only `INSERT` into one table among many read-only ones must be refused, naming that table.
4. The password must not appear in `Validation.toString()`, in the thrown exception's message, nor in the log, when the connection fails for every reason the tests cover.
5. status.io answering for `AWS US-East-2` while the host says `us-east-2`: the region must match; a region not on the page skips layer 1, never turns the row yellow or red.

---

## Part 3

### Task 1: The connection form and the catalog in the contract

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/{ConnectionForm,Catalog}.java`
- Modify: `backend/src/main/java/com/leonycosta/ward/provider/{Provider,ProviderController}.java`
- Modify: `backend/src/main/java/com/leonycosta/ward/provider/google/{GoogleCloudProvider,GoogleProducts}.java`, `provider/cloudflare/{CloudflareProvider,CloudflareProducts}.java`, test providers in `support/`
- Test: `backend/src/test/java/com/leonycosta/ward/provider/ProviderRegistryTest.java`

**Interfaces:**
- Produces: `enum ConnectionForm { STATUS_PAGE, READ_ONLY_KEY, DIRECT }`; `Provider.connectionForm()` (default `STATUS_PAGE`); `Provider.needsCredentials()` becomes `default … { return connectionForm() != ConnectionForm.STATUS_PAGE; }` and no class overrides it any more.
- Produces: `record Catalog(String statusPage, List<Check> everyProduct, List<CatalogProduct> products)`, nested `record CatalogProduct(String name, String statusComponent, List<Check> checks)`, `record Check(ProductStatus status, String code)`; `Provider.catalog()` (default: an empty catalog).
- Produces: `ProviderInfo(String key, String name, ConnectionForm connectionForm, boolean needsCredentials, boolean choosesResources, Catalog catalog)`.

- [ ] **Step 1: Failing tests** in `ProviderRegistryTest`:
  - `eachProviderSaysItsConnectionForm`: `GET /api/providers` → google-cloud and cloudflare `READ_ONLY_KEY`, `needsCredentials` true.
  - `theCatalogListsWhatWardWatches`: cloudflare's catalog has statusPage `https://www.cloudflarestatus.com`, a product "Cloudflare Workers" with statusComponent "Workers" and checks containing `(DOWN, catalog.cloudflare-no-deployment)` and `(WARNING, catalog.cloudflare-limit-close)`; google-cloud's `everyProduct` contains `(DOWN, catalog.google-billing-off)` and "Google Cloud Run" has `(WARNING, catalog.google-run-revision-failed)`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProviderRegistryTest` — Expected: FAIL (no `connectionForm` in the JSON).
- [ ] **Step 3: Implement.** Each provider's catalog lists every product of its `*Products` list with the checks its code really makes (read `inspect` for each `detail.*` and its status; a product without its own state gets `(UP, catalog.exists)`). Codes are `catalog.<provider>-<finding>`.
- [ ] **Step 4: Run** `./mvnw -q test` — Expected: all pass.

### Task 2: `NeonAddress` — the connection string

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/neon/NeonAddress.java`
- Test: `backend/src/test/java/com/leonycosta/ward/provider/neon/NeonAddressTest.java`

**Interfaces:**
- Produces: `record NeonAddress(String host, int port, String database, String user, String password, String region)` with `static Optional<NeonAddress> parse(String text)` and `Optional<String> problem(String text)` → `key.neon-not-a-connection` | `key.neon-not-neon`; `String jdbcUrl()` (Ward's own: `jdbc:postgresql://{host}:{port}/{database}?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory&connectTimeout=10&loginTimeout=10&socketTimeout=15&readOnly=true`); `toString()` without the password.

- [ ] **Step 1: Failing tests:** `parsesADirectAndAPooledHost` (`ep-cool-1.sa-east-1.aws.neon.tech` and `ep-cool-1-pooler…` → region `sa-east-1`; `ep-x.eastus2.azure.neon.tech` → `azure-eastus2`); `percentEncodedPasswordsAreDecoded`; `notAConnection` (`hello`, `mysql://…`, no password, no database → `key.neon-not-a-connection`); `onlyNeonHostsAndPort5432` (Review Focus 2 → `key.neon-not-neon`); `ward'sOwnUrlIgnoresPastedParameters` (Review Focus 1: `jdbcUrl()` has no `socketFactory`, has `sslmode=verify-full`); `toStringHidesThePassword`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=NeonAddressTest` — Expected: FAIL (class missing).
- [ ] **Step 3: Implement** with `java.net.URI` (scheme `postgres`/`postgresql`), host suffix `.neon.tech` checked on the parsed host.
- [ ] **Step 4: Run** the test — Expected: PASS.

### Task 3: `NeonStatusPage` — layer 1

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/neon/{NeonStatusPage,NeonEndpoints}.java`
- Modify: `backend/src/main/resources/application.properties` (`ward.neon.status-url=https://api.status.io/1.0/status/6878fc85709daa75be6c7e3c`)
- Test: `backend/src/test/java/com/leonycosta/ward/provider/neon/NeonStatusPageTest.java`

**Interfaces:**
- Produces: `Optional<Notice> notice(String region)` with `record Notice(ProductStatus status, String description)`; `NeonEndpoints(String statusPage)`.

- [ ] **Step 1: Failing tests** against MockWebServer with status.io's shape (`result.status[].name`, `.containers[].name/status/status_code`): `operationalIsNothing`; `degradedIsAWarningNamingComponentAndRegion` (300 → WARNING "Database Connectivity (AWS sa-east-1): Degraded Performance"); `maintenanceAndSecurityEventAreWarnings` (200, 600); `disruptionIsDown` (400, 500); `regionMatchesIgnoringCaseAndDashes` (Review Focus 5: container "AWS US-East-2" for region `us-east-2`); `otherComponentsAreIgnored` ("Console API" at 500 → nothing); `anUnknownRegionOrAFailingPageIsNothing`; `cachedForAMinute`.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement** like `CloudflareStatusPage` (same cache, same "failure = empty").
- [ ] **Step 4: Run** — Expected: PASS.

### Task 4: `NeonProvider.validate` — the read-only user

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/neon/{NeonConnector,JdbcNeonConnector,NeonProvider}.java`
- Modify: `backend/src/main/resources/messages.properties`, `messages_pt_BR.properties` (`key.neon-*`)
- Test: `backend/src/test/java/com/leonycosta/ward/provider/neon/NeonProviderTest.java`

**Interfaces:**
- Produces: `interface NeonConnector { Connection open(NeonAddress address) throws SQLException; }`; `JdbcNeonConnector` (the `@Component`, `DriverManager` with `address.jdbcUrl()` and user/password as `Properties`); `NeonProvider(NeonConnector, NeonStatusPage, Clock)`: key `neon`, name "Neon", `connectionForm() = DIRECT`.

- [ ] **Step 1: Failing tests** (static Testcontainers `postgres:18`; the test connector opens the container's URL with the address's user and password; `@BeforeAll` creates roles: `ward_reader` LOGIN with SELECT on a `flyway_schema_history`; `writer` with INSERT on `public.orders`; `maker` with CREATEDB; `owner` superuser):
  - `aReadOnlyUserIsValidWithDatabaseUserAndRegion` → account `test · ward_reader · sa-east-1`.
  - `aWrongPasswordIsRefused` → `key.neon-refused`.
  - `aUserThatCanWriteIsRefusedNamingWhat` (Review Focus 3): writer → `key.neon-can-write` with arg `INSERT on public.orders`; maker → `CREATEDB`; owner → `superuser`.
  - `notNeonIsRefusedWithoutConnecting` → `key.neon-not-neon`, connector never called.
  - `anUnreachableDatabaseSaysWhy`: connector throws `SQLException("Connection refused")` → `key.neon-unreachable` with that message.
  - `thePasswordNeverShows` (Review Focus 4): for each failing case, `Validation.toString()` lacks the password.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=NeonProviderTest` — Expected: FAIL.
- [ ] **Step 3: Implement.** Auth failure = SQLState `28P01` or `28000`. The can-write check, in order, first hit named: `pg_roles` flags of `current_user`; `pg_has_role(current_user, 'neon_superuser', 'member')` when that role exists; `has_database_privilege(current_database(), 'CREATE')`; `has_schema_privilege` CREATE on non-system schemas; `has_table_privilege` INSERT/UPDATE/DELETE/TRUNCATE on tables, views and partitions outside `pg_catalog`, `information_schema`, `pg_*`.
- [ ] **Step 4: Run** — Expected: PASS.

### Task 5: `NeonProvider.inspect` — layers 1 and 2

**Files:**
- Modify: `backend/src/main/java/com/leonycosta/ward/provider/neon/NeonProvider.java`
- Modify: `messages*.properties` (`detail.neon-*`)
- Test: `NeonProviderTest.java`

- [ ] **Step 1: Failing tests:**
  - `aHealthyDatabaseIsUpWithFlywayAndSize` → one product `postgres` "Neon Postgres", resources `[test]`, UP, `detail.neon-ok` with the Flyway version and a size text.
  - `withoutFlywayOnlyTheSize` → `detail.neon-size`.
  - `aFailedMigrationDoesNotChangeTheStatus` → newest row `success=false` → still UP, version of the newest successful one.
  - `fullIsDownAndCloseIsAWarning`: `ALTER ROLE ward_reader SET neon.max_cluster_size = '<MB>'` so the size is ≥ 100 % → DOWN `detail.neon-full`; ≥ 80 % → WARNING `detail.neon-close`; `-1` or missing → UP.
  - `cannotConnectIsDown` → DOWN `detail.neon-unreachable`; `aQuotaIsDownWithNeonsWords` (connector throws "Your account or project has exceeded the compute time quota") → DOWN `detail.neon-quota`.
  - `aRefusedPasswordMakesTheProviderUnreadable` → `inspect` throws, message without the password.
  - `layer1DownSkipsTheConnection` (status page 500 in `AWS sa-east-1` → DOWN `detail.provider-incident`, connector never called); `layer1WarningKeepsLayer2` (300 → WARNING `detail.provider-notice`; layer 2 DOWN wins).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement** (5 s `statement_timeout`; sizes as "42 MB" / "1.2 GB").
- [ ] **Step 4: Run** `./mvnw -q test` — Expected: all pass.

### Task 6: Screens — Neon in the key guide, the connection form's words

**Files:**
- Modify: `frontend/src/api/types.ts` (`ConnectionForm`, `Catalog`, `ProviderInfo`), `src/components/{ProviderKeyGuide,KeyInstructions,keys}.tsx/.ts`, `src/pages/GetAKey.tsx`, `src/i18n/{en,pt-BR}.json` (`keys.neon.*`, `guide.*` by form, `detail.neon-*`, `key.neon-*`), `src/test/data.ts`
- Test: `src/components/ProjectModal.test.tsx`, `src/pages/GetAKey.test.tsx`

- [ ] **Step 1: Failing tests:** `ProjectModal` — choosing Neon shows "Paste the connection string" and "Check connection", no file input, no resource picker, and Connect sends the string; `GetAKey` — Neon is choosable (no "soon"), its steps show the SQL block with `CREATE ROLE ward_reader` and no CLI column.
- [ ] **Step 2: Run** `npm test` — Expected: FAIL.
- [ ] **Step 3: Implement** (`hasKeyInstructions` gets `neon`; `stepsTitle` "In the Neon console"; `SOON` empty).
- [ ] **Step 4: Run** `npm test`, `./node_modules/.bin/tsc -b`, `npm run lint` — Expected: all pass.

### Task 7: The Providers page, docs, real test, commit

**Files:**
- Create: `frontend/src/pages/Providers.tsx`, `src/pages/Providers.test.tsx`
- Modify: `frontend/src/router.tsx`, `src/components/SideMenu.tsx`, `src/i18n/{en,pt-BR}.json` (`menu.providers`, `providers.*`, `catalog.*`), `backend/src/main/java/com/leonycosta/ward/config/SpaController.java` (`/providers`)
- Modify docs: `README.md`, `backend/README.md`, `frontend/README.md`, `backend/docs/generators/gen_package_structure.py`, `frontend/docs/generators/{gen_folder_structure,gen_routes}.py` (and regenerate the `.svg`s)

- [ ] **Step 1: Failing tests** in `Providers.test.tsx`: one section per provider with its name and form ("Read-only key", "Direct connection"); a status-page link; Cloudflare's table row "Cloudflare Workers" · "Workers" · a red "no active deployment" and a yellow "close to the free plan's daily requests"; Google's "billing off" above its table; a product without its own state shows "exists = up". `SideMenu` test: "Providers" between "How it works" and "How to get a key".
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement** the page (the catalog from `GET /api/providers` with TanStack Query), the route, the menu item (thin "stacked layers" icon), the SPA forward.
- [ ] **Step 4: Run** all checks (backend and frontend) — Expected: all pass. Update the READMEs and regenerate the diagrams.
- [ ] **Step 5: Real test with Leony:** create `ward_reader` in the Pack's Neon, connect it in the Pack project; confirm the role created by SQL is not in `neon_superuser`, `neon.max_cluster_size` exists, and the row shows the Flyway version and size. Fix any mismatch with a failing test first.
- [ ] **Step 6: Commit Part 3** (after asking Leony): `git add` the changed files; `git commit -m "Parte 3: Neon com conexão direta, forma de conexão e página Provedores"`.
