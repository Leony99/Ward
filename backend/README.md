# Ward: backend

Ward's API, sign-in, the checks of each project's providers and products, the reports, in Java 21 + Spring Boot 4.1. In production, this same app also serves the screens (the `frontend/` SPA, built into the jar).

## Contents

- [Diagrams](#diagrams)
- [How to run](#how-to-run)
- [Configuration (.env)](#configuration-env)
- [Sign in with GitHub and Google](#sign-in-with-github-and-google)
- [Languages](#languages)
- [Routes](#routes)
- [Packages](#packages)
- [Google Cloud provider](#google-cloud-provider)
- [Cloudflare provider](#cloudflare-provider)
- [Neon provider](#neon-provider)
- [Alert channels](#alert-channels)
- [The screens inside Spring](#the-screens-inside-spring)
- [Ticks, schedules and reports](#ticks-schedules-and-reports)
- [Security](#security)
- [Database](#database)
- [Tests](#tests)

## How to run

```bash
cp .env.example .env          # and change the values (see below)
docker compose up -d db       # PostgreSQL on port 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile turns off the session cookie's `secure` flag (localhost is http) and makes Ward tick itself every minute (`ScheduledCheck`). In production the Cloud Scheduler job `ward-check` ticks it every 5 minutes: see [google-cloud/README.md](../google-cloud/README.md#when-the-checks-run).

## Configuration (.env)

`.env` only lives on your computer (it is in `.gitignore`). The template, with an explanation of each value, is [.env.example](.env.example).

| Variable | What for |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL database |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | Sign in with GitHub |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Sign in with Google |
| `WARD_ALLOWED_EMAILS` | Who may sign in (e-mails or `@domain.com`, comma-separated). Empty, nobody gets in |
| `WARD_MASTER_KEY` | 32-byte AES key in Base64 that encrypts the alert targets (`openssl rand -base64 32`). Required |
| `WARD_INTERNAL_KEY` | Key of the `X-Ward-Key` header on `POST /internal/check` (local and tests). Required, at least 32 characters |
| `WARD_SCHEDULER_ACCOUNT`, `WARD_SCHEDULER_AUDIENCE` | Production only (set by `google-cloud/setup.sh`): the Cloud Scheduler job's service account and Ward's `/internal/check` address. With them, only a Google ID token for that account opens `/internal/check`, and the key above no longer does (`SchedulerAuth`) |
| `RESEND_API_KEY` | E-mail delivery through Resend. Empty, e-mail is off |
| `WARD_EMAIL_SENDER` | Sender of the e-mails (default `Ward <onboarding@resend.dev>`) |
| `WARD_DASHBOARD_URL` | Dashboard link at the end of every report |

## Sign in with GitHub and Google

There is no e-mail and password: the person signs in with GitHub or Google, and Spring Security handles the round trip (OAuth2).

1. The screen sends the browser to `/oauth2/authorization/github` (or `google`).
2. The provider asks the person to authorize and sends the browser back to `/login/oauth2/code/{github|google}`.
3. `GithubUserService` or `GoogleUserService` takes the account's **verified** e-mail and calls `ExternalLoginService.signIn`, which:
   - rejects an unverified e-mail or one outside `WARD_ALLOWED_EMAILS` (the screen gets `/sign-in?error=unauthorized`: "This account does not have access to Ward.");
   - returns the same user if the person already signed in with that provider;
   - links to the existing user if they already signed in with the other provider using the same e-mail;
   - otherwise, creates the user.
4. The session lives in PostgreSQL (Spring Session JDBC), so it survives Cloud Run restarts. It lasts **7 days** without use (`spring.session.timeout`: Spring Session reads its own property; `server.servlet.session.timeout` alone left it at 30 minutes) and is indexed by the Ward user id (the principal's name), whatever provider the person signed in with.

Any other sign-in failure (the person cancelled on GitHub or Google, GitHub did not answer within 10 s, or an unexpected error such as the database being down) goes back to `/sign-in?error=login-failed`: "Could not sign in. Try again." `LoginFailureHandler` decides which. Unexpected errors are turned into a sign-in failure by `LoginFailureHandler.unexpected` (the details go to the log), so the screen never ends on Spring's error page.

**Removing access from someone who already signed in:** remove the e-mail from `WARD_ALLOWED_EMAILS` (in `.env` or in the Cloud Run variables) and restart Ward. On their next call `SessionGuard`, which runs before every `/api` call, finds the e-mail off the list: every session of that person ends and the call gets **401** (the screen goes back to sign-in). The same happens if the user is deleted from the database.

**Sign out everywhere** (the profile menu): `POST /api/sessions/sign-out-everywhere` ends every session of the person, on every device, this one included (`SessionController`). A cookie someone else copied stops working with it.

**Creating the credentials:**

| Provider | Where | Callback address (development) |
|---|---|---|
| GitHub | github.com → Settings → Developer settings → OAuth Apps → New OAuth App | `http://localhost:5173/login/oauth2/code/github` |
| Google | console.cloud.google.com → APIs & Services → OAuth consent screen (test mode, with your e-mail as a test user) → Credentials → OAuth client ID → Web application | `http://localhost:5173/login/oauth2/code/google` |

The address uses port 5173 (the screen's in development): Vite forwards `/oauth2` and `/login/oauth2` to Spring on 8080.

**CSRF:** every write (`POST`, `PUT`, `DELETE`) needs the `X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN` cookie. The screen does it by itself.

## Languages

Ward speaks **English** (the default) and **Brazilian Portuguese**. The texts live in [messages.properties](src/main/resources/messages.properties) and [messages_pt_BR.properties](src/main/resources/messages_pt_BR.properties), read by Spring's `MessageSource`.

| What | Language used |
|---|---|
| API error messages (the ProblemDetail `detail`, including Bean Validation) | The request's `Accept-Language` (the screen sends its own). `Languages.localeResolver` turns any Portuguese into `pt-BR` and anything else into English |
| Alerts (e-mail and Discord) | The one the project owner saved in `users.locale`; none saved = English |

- **Errors carry a key, not a text:** `NotFoundException`, `RuleViolationException`, `ConflictException`, `DeliveryFailedException` and the 401 for a deleted account extend `LocalizedException` (HTTP status + message key + arguments). `ErrorHandler` turns the key into the text in the request language, e.g. `error.provider.unknown` with the provider key.
- **Report texts:** `AlertText` builds the title and the lines from the `report.*` and `alert.*` keys, with the date format of the language (`Nov 21, 05:00` or `21/11 05:00`) in the project's time zone. The checker's reasons (`timed out`, `host not found`…) are stored in English and translated in the report by the `check.error.*` keys.
- **Saving the language:** `PUT /api/me/locale` with `{"locale": "en"}` or `{"locale": "pt-BR"}`; anything else is 400. The screen saves it after sign-in (the browser's language, or the one chosen on the PT | EN switch).
- `spring.messages.fallback-to-system-locale=false`: a language without a file falls back to English, not to the server's language.

## Routes

| Method and path | Login | What it does |
|---|---|---|
| `GET /oauth2/authorization/{github\|google}` | no | Starts sign-in |
| `GET /api/me` | yes | Who is signed in: `{id, email, name, avatarUrl, locale}` |
| `PUT /api/me/locale` | yes | Saves the language: `{"locale": "en" \| "pt-BR"}` (200 with the same body as `GET /api/me`; 400 otherwise) |
| `POST /api/logout` | yes | Ends the session (204) |
| `POST /api/sessions/sign-out-everywhere` | yes | Ends every session of the person, on every device, this one included (204) |
| `GET /api/projects` | yes | The dashboard: `{projects: [{id, name, description, providers: [{id, provider, name, unreachable, error, inspectedAt, products: [{id, product, name, resources, status, detail, checkedAt}]}], schedule, reportMode, lastCheckAt, nextCheckAt}]}` |
| `POST /api/projects` | yes | Creates a project (201). `providers`: the keys of the connected providers in box order; an unknown key or a key sent twice = 400 |
| `PUT /api/projects/order` | yes | The order of the cards, after a drag: `{"ids": [...]}` with each of the user's projects exactly once (204; 400 otherwise). A new project goes to the end |
| `PUT /api/projects/{id}` | yes | Replaces name, description, providers and schedule (200) |
| `PUT /api/projects/{id}/report-mode` | yes | When the report goes out: `{"reportMode": "CHANGES" \| "ALWAYS"}` (200 with the project) |
| `POST /api/projects/{id}/check` | yes | "Check now": runs the project's checks right away, with the usual retry, and answers when they are done (204). Waits for a running tick first (and a tick that arrives meanwhile waits for it); 400 if no provider is connected; 409 if a tick kept running for over 60 s; 404 for someone else's project; 429 after 5 in a minute |
| `DELETE /api/projects/{id}` | yes | Deletes the project, its providers, products, history and channels (204) |
| `GET /api/providers` | yes | The providers a project can be connected to: `[{key, name, connectionForm, needsCredentials, choosesResources, catalog}]`, sorted by name. Each provider is a `Provider` bean. `connectionForm`: `STATUS_PAGE`, `READ_ONLY_KEY` (Google Cloud, Cloudflare) or `DIRECT` (Neon); `needsCredentials` follows from it. `choosesResources`: the key reaches more than the project (Cloudflare), so its resources are ticked. `catalog`: what Ward watches (`Catalog`: the status page, checks on every product, and per product its status-page component and its checks as `{status, code}` with `catalog.*` message keys), for the Providers page |
| `POST /api/providers/{key}/validate` | yes | Checks a key without saving it: `{credentials}` → `{account, problems: [{code, args}], resources}` (200 even with problems; 404 for an unknown provider; 400 for a key over 20,000 characters; 429 after 10 in a minute). `resources`: what the key reaches by product (`{"workers": ["shop-loja"]}`), for providers that choose resources |
| `GET /api/projects/{id}/providers/{provider}/resources` | yes | What a connected provider's stored key reaches now, by product, to tick again when editing (404 for someone else's project or a provider not connected; 429 after 20 in a minute) |
| `GET /api/projects/{id}/channels` | yes | The project's 3 channels: `[{type, active, maskedTarget, available}]` |
| `PUT /api/projects/{id}/channels` | yes | Saves the channels: `[{type, active, target}]` |
| `POST /api/projects/{id}/channels/{EMAIL\|DISCORD}/test` | yes | Sends a test message (204; 400 if the channel is off; 502 if the channel refuses; 429 after 5 in 10 minutes) |
| `POST /internal/check` | token / key | A tick: runs the due projects. In production, a Google ID token for the scheduler's account (`Authorization: Bearer`); locally, the `X-Ward-Key` header; without it, 401 (`SchedulerAuth`). Answers `{"ran": true, "projects": n}` (or `{"ran": false}` if another tick was still running) |
| `GET /actuator/health/liveness`, `/readiness` | no | Ward is up (does not query the database) |
| `GET /actuator/**` (the full `/actuator/health` included) | yes | Spring's own; the full health asks the database, so it needs a login (called in a loop by anyone, it would keep Neon awake) |

Without login, any `/api/**` answers **401** in JSON (`{"status":401,"title":"Unauthorized"}`), not a redirect.

**Errors:** always as `ProblemDetail` (`{status, title, detail}`), with the `detail` in the request language; the screen shows the `detail`.

| Situation | Response |
|---|---|
| Missing project **or someone else's** | 404 (both the same, so nothing reveals that the project exists) |
| Empty or too long field | 400, with the field and the reason |
| Unknown provider key | 400: "Unknown provider: nope." |
| A provider sent twice | 400: "Fake Cloud is connected twice." |
| Interval outside 15, 30, 60, 120, 360, 720 | 400: "Choose one of the intervals…" |
| 0 or more than 6 daily times, a repeated one, or minutes not in steps of 5 | 400: "Choose 1 to 6 different times, in steps of 5 minutes." |
| Unknown time zone | 400: "Unknown time zone." |

**Project (request):**

```json
{
  "name": "Shop",
  "description": "Clothing store",
  "providers": [{ "provider": "google-cloud", "credentials": "{ …the service account key JSON… }" }],
  "schedule": { "type": "DAILY", "intervalMinutes": null, "dailyTimes": ["06:00", "18:00"], "timeZone": "America/Sao_Paulo" }
}
```

- `providers`: the connected providers (`GET /api/providers` lists them), in the order of the boxes on the card. On `PUT`, a provider that stays keeps its connection, products and history; one that leaves is deleted with them. Each is `{provider, credentials, resources}`: the key only when new or replaced, and — for a provider that chooses resources — the ticked ones by product (`null` keeps the stored choice; nothing ticked = 400 "Choose which resources of Cloudflare this project uses").
- `credentials`: only for a provider that needs a key, and only when it is new or replaced; `null` keeps the stored key. The provider checks it again on save (400 "The key for Google Cloud was not accepted: …" or "Google Cloud needs a key."). It is stored encrypted and never comes back: the response has only `account`.
- `schedule`: `INTERVAL` with `intervalMinutes`, or `DAILY` with `dailyTimes`; the other field is ignored. `timeZone` comes from the browser. A new project: every 60 min, `America/Sao_Paulo`.
- In the response, each provider (box) carries its `name`, `inspectedAt` (its last successful read since Ward started; null = not yet) and its products (rows) in order; each product carries `name`, `resources` (the names of its resources), `status` (`UP`, `WARNING`, `DOWN` or `CHECKING`), `detail` (`{code, args}`, translated by the screen) and `checkedAt`. The project carries `reportMode`, `lastCheckAt` (its last run since Ward started) and `nextCheckAt` (its next time; null without providers).

## Packages

| Package | What it holds |
|---|---|
| `auth` | `SecurityConfig` (access rules, Content-Security-Policy, Referrer-Policy), `ExternalLoginService` (who may sign in and account linking), `GithubUserService` (GitHub), `GoogleUserService` (Google), `CurrentUser` (reads the signed-in user's id), `LoginFailureHandler` (where the screen goes back to if sign-in fails), `SessionGuard` + `SessionGuardConfig` (on every `/api` call: the account still exists and is still allowed), `SessionController` (sign out everywhere) |
| `user` | `User`, `ExternalLogin`, repositories and `MeController` (`/api/me`, `/api/me/locale`) |
| `project` | `Project`, `ProjectProvider` (a provider connected to a project: a box) and `ProviderProduct` (a product found in it: a row), `Schedule` (the times of a project, aligned to the clock), `ScheduleType`, `ReportMode`, `ProjectService` (rules: owner, provider keys, schedule), `ProjectController`, the DTOs and the `ProjectChanged` event |
| `config` | `ErrorHandler` (`ProblemDetail` responses in the request language), `LocalizedException` and its `NotFoundException` (404), `RuleViolationException` (400), `ConflictException` (409) and `TooManyRequestsException` (429), `Languages` (en and pt-BR), `SpaController` (serves the screens), `HttpClients` (timeout and size limit on every outgoing call), `RateLimiter` (calls per person), `BodySizeFilter` (request size), `ForwardedHeadersConfig` (which forwarded headers are believed) |
| `alert` | `AlertChannel` and `ChannelService` (each project's channels), `AlertService` (sends a project's report), `Report`/`ReportLine` (how a run went), `ReportPolicy` (whether it goes out), `AlertText` (the text, in the owner's language), `Notice` (title + lines + tone), `Notifier` with `EmailNotifier` (Resend) and `DiscordNotifier` (webhook) |
| `provider` | `Provider` (the contract each provider implements: `key`, `name`, `inspect`, which discovers the products and reads their status in one call; `choosesResources` / `resources` for a key that reaches more than the project), `ProviderConnection`, `Inspection`/`ProductReport`/`ProductStatus` (what a provider found), `Detail` (a message key + arguments, translated on screen and in reports), `ProviderRegistry` (every `Provider` bean; none is fine) and `ProviderController` (`/api/providers`) |
| `crypto` | `Encryptor` (AES-GCM, each value tied to its place), `Contexts` (those places), `ResealCiphertexts` (ties older values to their place on start) and `CryptoConfig` (reads the master key) |
| `check` | `CheckService` (the tick and "check now"), `DueProjects` (who runs on a tick), `ProductSync` (keeps the stored products in line with what a provider reports), `StatusRule` (down or not, what changed), `CurrentState` (products' status, last runs and last reads in memory), `MonitoredProjectCache` (monitored projects in memory), `StatusEvent` (history of changes), `CheckController` (`/internal/check`) and `SchedulerAuth` (who may call it), `ScheduledCheck` (the local profile's own tick, every minute), `CheckConfig` (the clock) |

## Google Cloud provider

`provider/google/GoogleCloudProvider` (key `google-cloud`), with `GoogleStatusPage` (layer 1). The two layers: [How a provider is checked](../README.md#how-a-provider-is-checked).

- **Access:** a read-only **service account key** that the person creates in their own project and sends through the guide on screen. Nothing links Ward's own Google Cloud to the projects people register (Leony's decision).
- **Checking a key** (on "Check key" and again on save):
  1. not the key's id the console lists (40 hex characters, often pasted by mistake: "this is the key's id, not the key"); JSON of at most 10 KB, `type` `service_account`, with `project_id` (in Google's format: it goes into the APIs' paths), `client_email` and `private_key`; `token_uri` must be `ward.google.token-uri` (Google's), so a forged key cannot make Ward call another address;
  2. a token, by the service-account flow done by hand: a JWT signed with the key (RS256) exchanged at `token_uri`, scope `cloud-platform` (the Cloud Asset API accepts no narrower scope; the roles, checked in step 3, are what keep the key read-only);
  3. `testIamPermissions` on the project, through the Cloud Resource Manager API (`SERVICE_DISABLED` → "turn on the Cloud Resource Manager API"): it must have the permissions of Cloud Asset Viewer (the inventory, with each resource's state: all of layer 2; and `searchAllIamPolicies`, for step 4) and Browser (`resourcemanager.projects.get`, to read billing), and none of the forbidden ones (writing or deleting, IAM, creating keys, making tokens or signing as another account, `secretmanager.versions.access`, `storage.objects.get`);
  4. the Cloud Asset API must answer (`SERVICE_DISABLED` → "turn on the Cloud Asset API"), and **every role** given to the key's account, on the project or on any resource in it (`searchAllIamPolicies`), must be Cloud Asset Viewer or Browser (`ALLOWED_ROLES`): an allow-list, so a role the deny-list does not know, a custom role, or one given on a single resource (Token Creator on another service account) is refused, naming it (`key.role-not-allowed`);
  5. the Cloud Billing API must answer (`SERVICE_DISABLED` → "turn on the Cloud Billing API").
- **Storing it:** `project_provider.credentials`, encrypted with AES-GCM (`Encryptor`, the master key outside the database), and `account` (`project · client e-mail`) to show. Decrypted only for the length of an inspection; never logged (`toString` hides it).
- **Reading, on each run** (the two layers of [How a provider is checked](../README.md#how-a-provider-is-checked)):
  1. **Inventory:** a token (reused until a minute before it expires) → Cloud Asset Inventory (`searchAllResources`, every page, **every resource type**, the default fields — `state` included) → the products of the catalog file `catalog/google-cloud.json` (read by `GoogleProducts`) in its order, with the `location`, labels and `state` of each resource. The catalog covers **every product of Google's status page** (238 titles): each product is found by its `assetTypes` (a resource of it) or, with no resource, by its `apis` turned on in the project (`serviceusage.googleapis.com/Service` with state `ENABLED`; the resource shown is the API's name, e.g. `translate.googleapis.com`); `notDetectable` lists, with why, the titles no project shows (consoles, tools, separate services, organization settings); `defaultApis` are the APIs on in every new project (and the three Ward needs): a product found only through them is **background**. Types the file lists under `ignore` (parts of other products, transient runs) are skipped; a type it does not know becomes a product of its own (key `speech/Config`, name "Config (speech)"), its state read by the word rule.
     - **App or background:** a product is background only when every one of its resources is Google's own — its name matches the product's `backgroundNames` (buckets `…_cloudbuild`, `run-sources-…`, `gcf-…`, `….appspot.com`; repositories `cloud-run-source-deploy`, `gcf-artifacts`; topics `cloud-builds`…; the `default` network, `default-allow-…` firewall rules and `default-route-…` routes; log buckets `_Default` and `_Required`; the default compute and App Engine service accounts) or it carries a `goog-managed-by…` label (the only rule for types the catalog does not know). Never by its type alone: what the person made is part of the app. A background product is never down: `ProductReport` turns its DOWN into a WARNING with the same reason.
  2. **Layer 1, Google:** `GoogleStatusPage` reads `ward.google.status-url` + `/incidents.json` (public, no token), at most once a minute for every project. An incident counts for a product when it has no `end`, its `status_impact` is `SERVICE_DISRUPTION` or `SERVICE_OUTAGE` (or `SERVICE_INFORMATION`, see below), it names the product (its status-page title, e.g. "Cloud Run", "Google Cloud Storage", or a wider one in `moreStatusTitles`: "Operations" for Cloud Logging, "Google Cloud Networking" for VPC, DNS, NAT and load balancing, "Cloud Memorystore", "Persistent Disk"; an API-only product counts as `global`) and `currently_affected_locations` holds a region of the product's resources, `global`, or nothing; a multi-region resource (`US`, `EU`, no digit) counts any region. Then the product is **down** with `detail.provider-incident` (the incident's text) and layer 2 is not read for it. An informative incident (`SERVICE_INFORMATION`) makes it a **warning** with `detail.provider-notice` instead, layer 2 still read (a red there wins); an outage wins over a notice. If the page does not answer, layer 1 is skipped for that run (logged; the last answer is kept).
  3. **Layer 2, the project:** billing first, read once (`cloudbilling` `v1/projects/{p}/billingInfo`; no `billingEnabled` = off): off = **every** remaining product down with `detail.billing-off`. Then **only the inventory** (Leony: one way for every product, no product's own API): a product **with a state** — its `states` in the catalog, `{"UP": [...], "WARNING": [...], "DOWN": [...]}` from the product's API reference (about 50: Cloud SQL `RUNNABLE` / `MAINTENANCE` / `FAILED`, VMs `RUNNING` / `TERMINATED`, GKE, Memorystore, Spanner, AlloyDB, Filestore, Scheduler `ENABLED` / `PAUSED`, Functions `ACTIVE` / `FAILED`…) — takes the worst `state` of its resources, with `detail.google-state` (the resource and its state); stopped or paused is **down** even on purpose (Leony); a value the table does not list follows `StateWords` (failed / error / stopped / paused = down; creating / updating / maintenance = warning; else up); a resource that came without a `state` counts as up. A product **without a state** (no `states`: Storage, Secret Manager, Artifact Registry, Cloud Run services and jobs, BigQuery, API-only products…) is **up** while it exists with billing on. A 2nd gen function runs on a Cloud Run service with its name: that service shows only under Cloud Functions (Cloud Run with only functions does not show). Some things the inventory's `state` cannot see: a Cloud Run service not ready, a Scheduler job whose last run failed, a Cloud SQL instance stopped from the console (still `RUNNABLE`).
  - A refused call (401/403/5xx) makes the box "no access". A key saved before the Browser role and the Cloud Billing API were needed shows the box "no access" with Google's message until they are added.
- **Addresses:** `ward.google.*` in `application.properties` (Google's); the tests point them to a fake Google (`MockWebServer`) with a real RSA key made in the test.

## Cloudflare provider

`provider/cloudflare/CloudflareProvider` (key `cloudflare`), with `CloudflareStatusPage` (layer 1) and `CloudflareProducts`, which reads the catalog file `catalog/cloudflare.json` (every component of `cloudflarestatus.com` that is a product — about 75 —, how each is found, its state table, its permission; and `notDetectable`, the components no account shows, with why). The same pattern as Google (Leony): layer 1 the status page, layer 2 the state of each resource or exists = up; only how a product is found differs, since Cloudflare has no inventory.

- **The key:** a Cloudflare **custom API token**, restricted to one account, with only Read permissions. **Required: Zone Read** (`required` in the catalog); each product's own Read permission (`permission`: Workers Scripts Read, Pages Read, Cloudflare Tunnel Read, Health Checks Read…) is **optional** — without it, its list answers 403 and the product just does not show. Pasted in the project's window.
- **Validation** (`validate`), every problem a message key (`key.cloudflare-*`):
  1. it reaches exactly one account (`GET /accounts`; none or two = refused);
  2. it is active: an account-owned token verifies at `/accounts/{id}/tokens/verify`, a user token at `/user/tokens/verify`;
  3. its own details (`/accounts/{id}/tokens/{token}` or `/user/tokens/{token}`, which need "API Tokens Read"; unreadable = refused, naming it): every allowed permission must be one Ward uses (`CloudflareProducts.ALLOWED`: the required ones, each product's own and "API Tokens Read"; an allow-list): one that does not end in "Read" is refused by name (`key.cloudflare-can-write`), and so is a Read one Ward does not use, since some read people's data (`key.cloudflare-not-used`); every needed one must be there (a missing one is named). The ids Cloudflare answers (account, token, zone) go into the next paths only if they are ids (`CloudflareProvider.id`);
  4. the account's resources by product, for the person to tick (`Validation.resources`).
- **The project's resources:** a token reaches the whole account, so `choosesResources` is true: the ticked resources are stored in `project_provider.resources` (one `product:name` per line, migration V8) and handed to the provider in `ProviderConnection.resources`. Only those are checked.
- **How a product is found** (`CloudflareProducts`): `list` — where its resources are listed, `{account}` the account id, `{zone}` each zone of the account (read page by page, `result_info.total_pages`, at most 50); `listField` / `nameField` — where the list is and what names a resource; `whole` — the product is one resource named after it when its list is not empty (Images, WARP devices…). These are the products the person ticks (the validation lists them). `zoneFeature` — every zone has it (DNS, CDN/Cache, WAF, Rules…): it comes with each ticked zone. `zoneSetting` — a zone has it when the setting at `path` has `field` = `value` (Argo `/zones/{zone}/argo/smart_routing` `value` `on`, Always Online, WebSockets…): it comes with the ticked zones where it is on.
- **Reading, on each run:** the lists of the ticked kind → for each product found:
  1. **Layer 1:** `CloudflareStatusPage` reads `ward.cloudflare.status-url` + `/api/v2/summary.json` (no token), at most once a minute. The product's components by exact name (`statusComponent` and `moreStatusComponents`, e.g. Tunnel also "Zero Trust"; DNS also "DNS Updates"): `major_outage` / `partial_outage`, or an open incident of impact `critical` / `major` on it = **down** (`detail.provider-incident`, layer 2 not read); degraded performance, maintenance or a minor incident = **warning** (`detail.provider-notice`), unless layer 2 finds worse.
  2. A ticked resource that is gone from the account = **down** (`detail.cloudflare-gone`).
  3. **Layer 2:** a product **with a state** (`stateField`, a dotted path in the resource, and `states` by colour: a zone's `status` `active` / `pending` / `moved`, a Tunnel's `healthy` / `degraded` / `down` / `inactive`, a Pages project's `latest_deployment.latest_stage.status`, a certificate pack's or custom hostname's `status`, a health check's, a Logpush job's or a load balancer's `enabled`…) takes the worst state of its ticked resources (`detail.resource-state`: the resource and its state); stopped, paused or off is down even on purpose; a value not listed follows `StateWords`. A product **without a state** (Workers, R2, KV, D1, Queues…) is **up** while it exists. Nothing else is read: no deployments, domains, certificates per Worker or daily request counts (Leony: the same pattern as Google).
  - A refused `GET /accounts` makes the box "no access".

## Neon provider

`provider/neon/NeonProvider` (key `neon`, `ConnectionForm.DIRECT`), with `NeonAddress` (the connection string), `NeonStatusPage` (layer 1) and `NeonConnector` / `JdbcNeonConnector` (opens the connection; the tests point it at a Testcontainers Postgres).

- **Why a direct connection:** Neon's API key cannot be made read-only, so Ward does not use it. The person creates, in Neon's SQL Editor, a user that can only read (`CREATE ROLE ward_reader WITH LOGIN PASSWORD '…';` — nothing more: Ward reads only the catalogs every user can read) and pastes `postgresql://ward_reader:<password>@<host>/<database>`.
- **The string** (`NeonAddress`): a `postgres://` or `postgresql://` URL with user, password, host and database (else `key.neon-not-a-connection`); the database and user names only letters, digits, `_` and `-` (else `key.neon-not-a-connection`: an encoded `?` or `&` in the database name would add parameters to Ward's URL — another `PGHOST`, `PGPORT`, `sslmode=disable` — after the host check); the host under `.neon.tech`, port 5432 (else `key.neon-not-neon`: Ward connects nowhere else). Ward builds **its own** JDBC URL from host, port and database only — `sslmode=verify-full` with Java's trust store, connect/login 10 s, socket 15 s, read-only with `readOnlyMode=always` (every statement inside a read-only transaction) — and ignores every pasted parameter (some pgjdbc parameters load classes). User and password go as connection properties, never in a URL; `toString` hides the password. The region comes from the host (`ep-….sa-east-1.aws.neon.tech` → `sa-east-1`; Azure → `azure-…`).
- **Validation** (`validate`): it connects (wrong user or password, SQLState `28P01` / `28000` → `key.neon-refused`; anything else → `key.neon-unreachable` with Neon's message, cleaned of the password), then refuses a user that can write, naming the first power found (`key.neon-can-write`): superuser, `CREATEROLE`, `CREATEDB`, `BYPASSRLS`, `REPLICATION`, a member of any role but the read-only predefined ones (`pg_read_all_data`, `pg_monitor`…; a role it can `SET ROLE` to counts even `WITH INHERIT FALSE`, and `neon_superuser` too), `CREATE` on the database or a schema, `INSERT` / `UPDATE` (on the table or a single column) / `DELETE` / `TRUNCATE` / `TRIGGER` on a table, `USAGE` / `UPDATE` on a sequence. The same check runs again on every reading: a user given more after it was saved is not read any more (the box says "no access"). Account shown: `{database} · {user} · {region}`.
- **The products** (`NeonProducts`, the catalog file `catalog/neon.json`, the same shape as Google's and Cloudflare's): every component of neonstatus.com is a product or under `notDetectable` with why. The database (`postgres` "Neon Postgres", "Database Connectivity") always shows; another product shows when its `foundBy` query returns a row in the database: Neon Auth ("Managed Better Auth", the `neon_auth` schema), the Data API ("Data API", the `pg_session_jwt` extension). Their resource is the database.
- **Reading, on each run** (the project's schedule; connecting wakes a sleeping database):
  1. **Layer 1:** `NeonStatusPage` reads `ward.neon.status-url` (status.io's API for neonstatus.com, no key), at most once a minute: each product's component, in the container of the database's region (matched ignoring case, dashes and the "AWS" prefix). Codes 400 / 500 = **down** (`detail.provider-incident`; for the database, Ward does not connect); 200 / 300 / 600 = **warning** (`detail.provider-notice`) unless layer 2 finds worse. A region not on the page, or the page not answering, skips layer 1.
  2. **Layer 2:** the database **has a state**, its connection (5 s statement timeout): `connected` = **up**; `unreachable` or `quota-exceeded` (Neon's message says a quota was exceeded) = **down**, with Neon's words (`detail.neon-unreachable` / `detail.neon-quota`). Without a connection Ward cannot see what else the database has: only the database shows. The other products have **no state**: up while the database has them. Nothing else is read (no size, no Flyway version: Leony, the same pattern as the others).
  - A wrong password or a removed user makes `inspect` throw: the box says "no access" — Ward lost its access, the project may be fine.
- **Catalog** (`catalog()`): `NeonProducts.catalog()` — neonstatus.com; each product with its component and its states (the database) or "exists = up".

## Alert channels

Each project chooses where its report goes:

| Channel | Target | Rules |
|---|---|---|
| E-mail | An e-mail; empty = the account e-mail | Sent through the Resend API |
| Discord | The URL of the channel's webhook | Only accepts `https://discord.com/api/webhooks/...` (or `discordapp.com`, the `ptb.` and `canary.` test builds and an optional `?thread_id=`) |
| WhatsApp | — | Shows with `available: false` and cannot be turned on (soon) |

- **Encrypted targets:** stored in the database with AES-GCM (`Encryptor`), with the master key outside the code. The Discord webhook works like a password (whoever has the URL can post in the channel), so the API only returns its end (`…/xyz_9`).
- **Editing without resending the webhook:** a null `target` keeps what is already saved.
- **Report text:** see [Ticks, schedules and reports](#ticks-schedules-and-reports). The channel test sends `Alert test — Shop` (or `Teste de alerta — Shop`).
- **Failures:** a channel that refuses or does not answer within 10 s becomes a `DeliveryFailedException`, without exposing the target.

## The screens inside Spring

In production, the frontend build lives in `src/main/resources/static/` (the [Dockerfile](../Dockerfile) copies it there). Spring serves those files by itself: `/` returns `index.html` and `/assets/...` returns the `.js` and `.css`.

React routes, like `/sign-in`, are not files. On an F5 on them, `SpaController` returns `index.html` and React shows the right screen. It only applies to single-level paths without a dot. Spring's paths (`api`, `oauth2`, `login`, `internal`, `actuator`, `error`) never become a screen: a missing `/api/...` gives 401 or 404 in JSON.

## Ticks, schedules and reports

A **tick** is one call to `POST /internal/check`: the Cloud Scheduler job `ward-check` makes one every 5 minutes in production, and `ScheduledCheck` every minute in the `local` profile (`ward.check.scheduled=true`). `CheckService.tick()`:

1. Takes the monitored projects from `MonitoredProjectCache` (schedule, report mode, the connected providers in box order and the products already known in each): an in-memory list, reloaded when a project changes, when a run changed the stored products and, as a safety net, every 6 h. A connection whose provider Ward no longer has is left out.
2. Picks the due ones (`DueProjects`):

   | Reason | When |
   |---|---|
   | `SCHEDULED` | one of its times is between the previous tick and now (at most 15 min back; the first tick after a start looks 5 min back) |
   | `SAVED` | it was created or edited since the last tick (also a change of report mode) |
   | `WARMUP` | it has not run since Ward started |

   Outside the ticks, the card's "check now" button (`POST /api/projects/{id}/check`) runs one project right away with the reason `MANUAL`. It shares the tick's lock: it waits for a running tick, and a tick that arrives meanwhile is ignored (the next tick's window reaches back, so no time is lost).

3. Runs them **at the same time**, each in a virtual thread. Inside a project, every connected provider is inspected at the same time (`Provider.inspect`: discover the products and read their status), each with a 20 s ceiling (`ward.check.per-provider-timeout`). A provider that failed, or reported a product `DOWN`, gets **one more attempt** after `ward.check.retry-delay` (5 s); the second answer wins.
4. Keeps the stored products in line (`ProductSync`): new ones are inserted, the ones that disappeared are deleted with their history, and nothing is written when nothing changed. Then applies the `StatusRule` per product, keeps the new state in `CurrentState` and records **only the changes** in the database.
5. Sends **one report per project**, if the `ReportPolicy` says so, through the project's active channels, in the owner's language.

**Schedule** (`Schedule`): every 15, 30, 60, 120, 360 or 720 minutes counted from midnight in the project's time zone (all of them divide 24 h), or 1 to 6 fixed times a day, in steps of 5 minutes (the tick's step). Daylight saving: a time that does not exist that day is skipped; one that happens twice runs once. A time that falls while Ward is down is skipped.

**Status rule** (`StatusRule`), per product and per run. A product is `UP` (green), `WARNING` (yellow: a warning, still working) or `DOWN` (red: something keeps the project from working normally); see [How a provider is checked](../README.md#how-a-provider-is-checked). Every change of status is recorded; only `DOWN` is downtime.

| Last answer (the retry's, if there was one) | Change |
|---|---|
| down | `WENT_DOWN` if the last record was not down, or it is the product's first record |
| up or warning, after a recorded down | `CAME_BACK` (with the downtime) |
| warning, after a recorded up | `WARNED` |
| up, after a recorded warning | `CLEARED` |
| the same as the last record, or the first record (not down) | nothing (the first record is written, it is not news) |

`status_event` gets a row only on a change, or on the product's first record (migration V7 turned the old `SLEEPING` / `PRESENT` rows into `UP`). After a restart, the state comes from the product's last event, so a restart during an outage does not report it again.

**Reports** (`ReportPolicy`):

| Run | `CHANGES` (default) | `ALWAYS` |
|---|---|---|
| a product went down or came back, got a warning or lost it | sends | sends |
| scheduled, nothing changed | — | sends |
| just saved, warming up or "check now", nothing changed | — | — |

```
Shop — Google Cloud Run is down · check of 06:00      (pt-BR: … Google Cloud Run fora do ar · checagem das 06:00)

✕ Google Cloud
    Google Cloud Run · HTTP 503 · down since Nov 21, 05:00
⚠ Cloudflare
    Cloudflare Workers · notice from the provider: Workers: degraded performance
✓ Neon

Dashboard: https://ward-….run.app
```

- The title states a status only when something is down or has a warning: one changed product is named (`Google Cloud Run is down`, `… has a warning`), or one provider that could not be read; otherwise `1 down`, else `1 warning` / `2 warnings`. With nothing down and no warning it is only the project and the time, `Shop · check of 06:00` (the lines say what came back). The time is the slot's, in the project's time zone.
- Lines, like the dashboard: **one line per provider** with the icon of its worst status (`✕` something down or it could not be read, `⚠` a warning, `✓` all up) — first those that could not be read (or can be read again), then the others in box order; under each, **indented**, why it could not be read (or `can be read again`) and each product with news or a problem, `<product> · <detail>` (the changed ones first, then down, then warnings; `· warning cleared`, `· was down for 2 h 0 min`). The indent is made of no-break spaces (`AlertText.INDENT`): Discord trims ordinary spaces at a line's start. A blank line sets the dashboard link apart; on Discord a first line with a zero-width space (Discord trims leading blank lines) leaves a gap under the title — e-mail's title is the subject. The detail is a message key from the provider (e.g. `detail.http-status`), translated; a product that came back adds `was down for 2 h 0 min`.
- Discord colors the card by the tone: red if something is down, yellow if nothing is down but something has a warning, mint if everything is up, cyan for the channel test.

**Connection pool:** `minimum-idle=0` and a 1 min `idle-timeout` in Hikari. An idle connection is closed, so nothing keeps Neon awake between uses.

**Why the status lives in memory:** writing on every tick would keep Ward's Neon always awake (it only sleeps after 5 min without use) and spend the free quota. With memory, the database is only touched when something changes, when a project is edited, when someone uses the dashboard and on the first tick after a start. That is why Ward's Cloud Run runs with **at most 1 instance**: two would have different memories.

**Cases the tick handles:**

- **Ward restarted during an outage:** the last event is `DOWN`, so it does not report "down" again; when the product comes back, the report says it is up, with the downtime.
- **A product disappears from its provider:** it is deleted with its history and leaves memory; nothing is reported about it.
- **A provider or project removed, even in the middle of a tick:** its products are forgotten, the result is discarded, nothing is reported, and the project's "last check" leaves memory.
- **Two ticks at the same time:** the second is ignored (`{"ran": false}`).
- **One provider failing** (an API error, no access, past the 20 s ceiling) on both attempts: only its box is affected. It becomes **unreachable** (`unreachable: true` and the `error` on the dashboard), its products keep their last status, and the report says so once when it starts (`✕ Google Cloud · could not read the provider: …`) and once when it can be read again (`✓ Google Cloud · can be read again`). The other providers of the project and the other projects carry on.
- **One project failing** (a channel that refuses, the channels or the owner's language unreadable, the database down when recording): goes to the log, and the other projects carry on. The report goes out even if recording the history fails; without the language, it goes out in English.
- **Database down when loading a product's history** (after a restart): that product sits out the run and is tried in the next one; the others carry on.

## Security

What protects Ward and the keys people give it (a review on 2026-11-27 found and closed these; see the code's comments for each):

- **Keys that can only read:** Google by an allow-list of roles on every resource (`GoogleCloudProvider`), Cloudflare by an allow-list of permissions (`CloudflareProducts.ALLOWED`), Neon by the user's powers, checked at validation and on every reading (`NeonProvider.canWrite`). A Neon string cannot point Ward anywhere but Neon (`NeonAddress`).
- **Stored keys:** AES-GCM, each value tied to its place as associated data (`Encryptor`, `Contexts`): a key copied to another owner's project does not decrypt. `ResealCiphertexts` ties older values to their place when Ward starts.
- **Pages:** `Content-Security-Policy` (only Ward's own scripts, which only talk to Ward; no framing) and `Referrer-Policy: same-origin` (`SecurityConfig`). CSRF on every write; cookies HttpOnly, Secure, SameSite.
- **Sessions:** 7 days; `SessionGuard` checks on every call that the account exists and is still allowed; "Sign out everywhere".
- **Limits:** calls that reach out to someone else, per person (`RateLimiter`: checking keys 10/min, listing resources 20/min, test messages 5/10 min, check now 5/min; 429 with the seconds to wait); request bodies at most 256 KB (`BodySizeFilter`) and fields by `@Size` (a key at most 20,000 characters, at most 500 resources a product); outgoing answers at most 32 MB and 10 s (`HttpClients`); at most 100 pages of a provider's list.
- **The scheduler:** "check now" cannot keep the ticks away (a tick waits for it); `/internal/check` opens only to Google's ID token for the scheduler's account in production (`SchedulerAuth`).
- **Forwarded headers:** only `X-Forwarded-Proto` and `X-Forwarded-For` (what Cloud Run sets) are believed; a host sent by the visitor is dropped (`ForwardedHeadersConfig`).
- **The full health** needs a login (it asks the database).

## Database

The tables are created by Flyway, from [V1__init.sql](src/main/resources/db/migration/V1__init.sql); [V2__check_schedules.sql](src/main/resources/db/migration/V2__check_schedules.sql) adds each project's schedule and report mode, [V3__project_position.sql](src/main/resources/db/migration/V3__project_position.sql) the order of the cards, [V4__project_providers.sql](src/main/resources/db/migration/V4__project_providers.sql) the providers connected to a project and their products, [V5__products_replace_components.sql](src/main/resources/db/migration/V5__products_replace_components.sql) removes the hand-made components (and their history) and makes the history per product, [V6__provider_credentials.sql](src/main/resources/db/migration/V6__provider_credentials.sql) adds a connection's encrypted key and its account, [V7__three_statuses.sql](src/main/resources/db/migration/V7__three_statuses.sql) turns the old `SLEEPING` / `PRESENT` history into `UP`, [V8__provider_resources.sql](src/main/resources/db/migration/V8__provider_resources.sql) adds the resources ticked for a connection, and [V9__product_background.sql](src/main/resources/db/migration/V9__product_background.sql) marks a product as background (never red). Neon needs no migration: its connection string is stored like a key (encrypted, `project_provider.credentials`). Hibernate only validates (`ddl-auto=validate`).

| Table | What it stores |
|---|---|
| `users` | Who uses Ward (lowercase e-mail, name, picture, language) |
| `external_login` | Each way a user signs in: (`GITHUB`, GitHub id), (`GOOGLE`, Google id) |
| `project` | The projects (with their schedule, report mode and card order) |
| `project_provider`, `provider_product` | The providers connected to a project (the boxes, with the encrypted key and whose it is, for providers that need one) and the products found in each (the rows, with the names of their resources). Editing a project keeps the connections whose keys stay; removing one deletes its products |
| `status_event` | Only the status changes of each product (down, back) and its first status |
| `alert_channel` | Where each project's report goes, with the encrypted target |
| `spring_session*` | The login sessions |

Expired sessions are cleaned once a day, at 4 a.m. Spring's default is every minute, which would keep Neon always awake.

## Tests

```bash
./mvnw test
```

- They start a disposable PostgreSQL in Docker (Testcontainers): Docker Desktop must be running.
- They do not use `.env`: the values live in [IntegrationTest](src/test/java/com/leonycosta/ward/support/IntegrationTest.java).
- `asUser(id)` makes the call as a signed-in user (simulated session + CSRF); `newUser()` creates one; `inPortuguese(...)` sends `Accept-Language: pt-BR`.
- English is asserted by default; every bilingual surface (errors, validation, reports, the locale route) also has a pt-BR test.
- `CheckServiceTest` replaces the clock with a fake one that only moves forward (`tick()` = 5 min later, `nextHour()` = the next whole hour) and the retry delay with 50 ms.

## Diagrams

| Diagram | What it shows |
|---|---|
| [docs/folder-structure.svg](docs/folder-structure.svg) | The backend folders and what each one holds |
| [docs/package-structure.svg](docs/package-structure.svg) | The packages, the classes and who uses whom |
| [docs/flow.svg](docs/flow.svg) | The code of one tick, step by step, up to the Discord report |
| [docs/routes.svg](docs/routes.svg) | Each route: file, what it does, login and data |
| [docs/erd.svg](docs/erd.svg) | The tables, the columns and the relations |

Generated by the scripts in [docs/generators](docs/generators), from the code. When the code changes, update the script and run it again (see [TOOLS.md](../TOOLS.md#python-only-for-the-diagrams)).
