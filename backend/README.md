# Ward: backend

Ward's API, sign-in, component checks and alerts, in Java 21 + Spring Boot 4.1. In production, this same app also serves the screens (the `frontend/` SPA, built into the jar).

## Contents

- [Diagrams](#diagrams)
- [How to run](#how-to-run)
- [Configuration (.env)](#configuration-env)
- [Sign in with GitHub and Google](#sign-in-with-github-and-google)
- [Languages](#languages)
- [Routes](#routes)
- [Packages](#packages)
- [Alert channels](#alert-channels)
- [The screens inside Spring](#the-screens-inside-spring)
- [Check cycle](#check-cycle)
- [HTTP check](#http-check)
- [Database](#database)
- [Tests](#tests)

## How to run

```bash
cp .env.example .env          # and change the values (see below)
docker compose up -d db       # PostgreSQL on port 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

The `local` profile turns off the session cookie's `secure` flag (localhost is http) and turns on the automatic check every minute (in production, Cloud Scheduler triggers it).

## Configuration (.env)

`.env` only lives on your computer (it is in `.gitignore`). The template, with an explanation of each value, is [.env.example](.env.example).

| Variable | What for |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL database |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | Sign in with GitHub |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Sign in with Google |
| `WARD_ALLOWED_EMAILS` | Who may sign in (e-mails or `@domain.com`, comma-separated). Empty, nobody gets in |
| `WARD_MASTER_KEY` | 32-byte AES key in Base64 that encrypts the alert targets (`openssl rand -base64 32`). Required |
| `WARD_INTERNAL_KEY` | Key of the `X-Ward-Key` header that Cloud Scheduler sends on `POST /internal/check`. Required |
| `RESEND_API_KEY` | E-mail delivery through Resend. Empty, e-mail is off |
| `WARD_EMAIL_SENDER` | Sender of the e-mails (default `Ward <onboarding@resend.dev>`) |
| `WARD_DASHBOARD_URL` | Dashboard link at the end of every alert |

## Sign in with GitHub and Google

There is no e-mail and password: the person signs in with GitHub or Google, and Spring Security handles the round trip (OAuth2).

1. The screen sends the browser to `/oauth2/authorization/github` (or `google`).
2. The provider asks the person to authorize and sends the browser back to `/login/oauth2/code/{github|google}`.
3. `GithubUserService` or `GoogleUserService` takes the account's **verified** e-mail and calls `ExternalLoginService.signIn`, which:
   - rejects an unverified e-mail or one outside `WARD_ALLOWED_EMAILS` (the screen gets `/sign-in?error=unauthorized`: "This account does not have access to Ward.");
   - returns the same user if the person already signed in with that provider;
   - links to the existing user if they already signed in with the other provider using the same e-mail;
   - otherwise, creates the user.
4. The session lives in PostgreSQL (Spring Session JDBC), so it survives Cloud Run restarts.

Any other sign-in failure (the person cancelled on GitHub or Google, GitHub did not answer within 10 s, or an unexpected error such as the database being down) goes back to `/sign-in?error=login-failed`: "Could not sign in. Try again." `LoginFailureHandler` decides which. Unexpected errors are turned into a sign-in failure by `LoginFailureHandler.unexpected` (the details go to the log), so the screen never ends on Spring's error page.

**Removing access from someone who already signed in:** removing the e-mail from `WARD_ALLOWED_EMAILS` only blocks **new** sign-ins; the session of whoever is already signed in stays valid for up to 30 days. To end it right away:

1. remove the e-mail from `WARD_ALLOWED_EMAILS` (in `.env` or in the Cloud Run variables) and restart Ward;
2. delete the sessions in the database (on Neon: dashboard → SQL Editor):

   ```sql
   DELETE FROM spring_session;   -- ends ALL sessions (the attributes go in cascade)
   ```

   Everyone has to sign in again; whoever is still on the list gets in normally, and whoever left is rejected. (Deleting only one person's session requires their id at the provider, which is in `principal_name`; with a single owner, deleting all of them is simpler.)

If the user is deleted from the database while the session is still alive, `GET /api/me` answers **401** and the screen goes back to sign-in.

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

- **Errors carry a key, not a text:** `NotFoundException`, `RuleViolationException`, `DeliveryFailedException` and the 401 for a deleted account extend `LocalizedException` (HTTP status + message key + arguments). `ErrorHandler` turns the key into the text in the request language, e.g. `error.component.blocked-url` with the component name.
- **Alert texts:** `AlertText` builds the title and the lines from the `alert.*` keys, with the date format of the language (`Nov 19, 10:05` or `19/11 10:05`, São Paulo time). The checker's reasons (`timed out`, `host not found`…) are stored in English and translated in the alert by the `check.error.*` keys.
- **Saving the language:** `PUT /api/me/locale` with `{"locale": "en"}` or `{"locale": "pt-BR"}`; anything else is 400. The screen saves it after sign-in (the browser's language, or the one chosen on the PT | EN switch).
- `spring.messages.fallback-to-system-locale=false`: a language without a file falls back to English, not to the server's language.

## Routes

| Method and path | Login | What it does |
|---|---|---|
| `GET /oauth2/authorization/{github\|google}` | no | Starts sign-in |
| `GET /api/me` | yes | Who is signed in: `{id, email, name, avatarUrl, locale}` |
| `PUT /api/me/locale` | yes | Saves the language: `{"locale": "en" \| "pt-BR"}` (200 with the same body as `GET /api/me`; 400 otherwise) |
| `POST /api/logout` | yes | Ends the session (204) |
| `GET /api/projects` | yes | The dashboard: `{lastCheckAt, projects: [{id, name, description, components: [...]}]}` |
| `POST /api/projects` | yes | Creates a project with its components (201) |
| `PUT /api/projects/{id}` | yes | Replaces name, description and components (200) |
| `DELETE /api/projects/{id}` | yes | Deletes the project, its components, history and channels (204) |
| `GET /api/projects/{id}/channels` | yes | The project's 3 channels: `[{type, active, maskedTarget, available}]` |
| `PUT /api/projects/{id}/channels` | yes | Saves the channels: `[{type, active, target}]` |
| `POST /api/projects/{id}/channels/{EMAIL\|DISCORD}/test` | yes | Sends a test message (204; 400 if the channel is off; 502 if the channel refuses) |
| `POST /internal/check` | key | One check cycle. Requires the `X-Ward-Key` header; without it, 401. Answers `{"ran": true}` (or `false` if another cycle was already running) |
| `GET /actuator/health/liveness` | no | Ward is up (does not query the database) |

Without login, any `/api/**` answers **401** in JSON (`{"status":401,"title":"Unauthorized"}`), not a redirect.

**Errors:** always as `ProblemDetail` (`{status, title, detail}`), with the `detail` in the request language; the screen shows the `detail`.

| Situation | Response |
|---|---|
| Missing project **or someone else's** | 404 (both the same, so nothing reveals that the project exists) |
| Empty or too long field | 400, with the field and the reason |
| More than 10 components | 400 |
| Invalid address or blocked by the SSRF guard | 400, naming the component |
| `PUT` with the id of another project's component | 400 |

**Project and components (request):**

```json
{
  "name": "Pack",
  "description": "Clothing store",
  "components": [
    { "id": null, "name": "Site", "providerLabel": "Cloudflare Workers", "url": "https://pack-loja.pack-frontend.workers.dev" },
    { "id": null, "name": "PostgreSQL", "providerLabel": "Neon", "url": null }
  ]
}
```

- The list order is the order of the boxes (and arrows) on the card.
- On `PUT`, a component with an `id` stays the same one; without `id` it is new; one that is not sent is deleted.
- Empty or null `url`: the component is "unmonitored".
- Each component in the response carries `status` (`UP`, `DOWN`, `UNMONITORED`, `CHECKING`), `httpStatus`, `latencyMs`, `error` and `checkedAt`.

## Packages

| Package | What it holds |
|---|---|
| `auth` | `SecurityConfig` (access rules), `ExternalLoginService` (who may sign in and account linking), `GithubUserService` (GitHub), `GoogleUserService` (Google), `CurrentUser` (reads the signed-in user's id), `LoginFailureHandler` (where the screen goes back to if sign-in fails) |
| `user` | `User`, `ExternalLogin`, repositories and `MeController` (`/api/me`, `/api/me/locale`) |
| `project` | `Project`, `Component`, `ProjectService` (rules: owner, component limit, SSRF), `ProjectController`, the DTOs and the `ProjectChanged` event |
| `config` | `ErrorHandler` (`ProblemDetail` responses in the request language), `LocalizedException` and its `NotFoundException` (404) and `RuleViolationException` (400), `Languages` (en and pt-BR), `SpaController` (serves the screens), `HttpClients` (10 s timeout on calls to GitHub, Resend and Discord) |
| `alert` | `AlertChannel` and `ChannelService` (each project's channels), `Notifier` with `EmailNotifier` (Resend) and `DiscordNotifier` (webhook), `AlertText` (the message text, in the owner's language) |
| `crypto` | `Encryptor` (AES-GCM) and `CryptoConfig` (reads the master key) |
| `check` | `CheckService` (the cycle), `AlertRule` (when it is down, when to alert), `CurrentState` (status in memory), `MonitoredComponentCache` (monitored components in memory), `Checker` and `HttpChecker` (the GET), `SsrfGuard`, `StatusEvent` (history of changes), `CheckController` (`/internal/check`), `ScheduledCheck` (the minute-by-minute in the local profile) |

## Alert channels

Each project chooses where it sends alerts:

| Channel | Target | Rules |
|---|---|---|
| E-mail | An e-mail; empty = the account e-mail | Sent through the Resend API |
| Discord | The URL of the channel's webhook | Only accepts `https://discord.com/api/webhooks/...` (or `discordapp.com`, the `ptb.` and `canary.` test builds and an optional `?thread_id=`) |
| WhatsApp | — | Shows with `available: false` and cannot be turned on (soon) |

- **Encrypted targets:** stored in the database with AES-GCM (`Encryptor`), with the master key outside the code. The Discord webhook works like a password (whoever has the URL can post in the channel), so the API only returns its end (`…/xyz_9`).
- **Editing without resending the webhook:** a null `target` keeps what is already saved.
- **Message text** (the same on both channels, in the owner's language): title `Pack API is down — Pack` (or `Pack API caiu — Pack`), address, reason (`HTTP 503` or the error), time in `America/Sao_Paulo` and the dashboard link. On "back up", also how long it was down.
- **Failures:** a channel that refuses or does not answer within 10 s becomes a `DeliveryFailedException`, without exposing the target.

## The screens inside Spring

In production, the frontend build lives in `src/main/resources/static/` (the [Dockerfile](../Dockerfile) copies it there). Spring serves those files by itself: `/` returns `index.html` and `/assets/...` returns the `.js` and `.css`.

React routes, like `/sign-in`, are not files. On an F5 on them, `SpaController` returns `index.html` and React shows the right screen. It only applies to single-level paths without a dot. Spring's paths (`api`, `oauth2`, `login`, `internal`, `actuator`, `error`) never become a screen: a missing `/api/...` gives 401 or 404 in JSON.

## Check cycle

Every minute, Cloud Scheduler calls `POST /internal/check` (in the `local` profile, `ScheduledCheck` calls it). `CheckService.checkAll()`:

1. Takes the components with an address from `MonitoredComponentCache`: an in-memory list, reloaded when a project changes and, as a safety net, every 6 h.
2. For a component not yet in memory (Ward just started), reads its last event **for the current address**, to know whether an outage had already been alerted.
3. Checks all of them at the same time, each in a virtual thread: a slow component does not delay the others.
4. Applies the `AlertRule`, keeps the new state in `CurrentState` and records **only the changes** in the database.
5. Sends the alerts through the project's active channels, in the owner's language.

**Alert rule:**

| Situation | Status | Alert | Recorded in the database |
|---|---|---|---|
| 1st failure | stays what it was (it may just be a blip) | — | — |
| 2nd failure in a row | `DOWN` | **down** | `DOWN` (with the time of the 1st failure) |
| 3rd failure onwards | `DOWN` | — | — |
| Good response after an alerted outage | `UP` | **back up**, with the downtime | `UP` |
| Good response without an outage | `UP` | — | only if the component never had an event |

**Connection pool:** `minimum-idle=0` and a 1 min `idle-timeout` in Hikari. An idle connection is closed, so nothing keeps Neon awake between uses.

**Why the status lives in memory:** writing every minute would keep Ward's Neon always awake (it only sleeps after 5 min without use) and spend the free quota. With memory, the database is only touched when something changes, when someone uses the dashboard and once when Ward starts. That is why Ward's Cloud Run runs with **at most 1 instance**: two would have different memories.

**Cases the cycle handles:**

- **Ward restarted during an outage:** the last event is `DOWN`, so it does not alert "down" again; when the component comes back, it alerts "back up".
- **Address changed:** that component's state starts over, and the new address does not inherit the old one's outage (events keep the URL).
- **Component removed, even in the middle of a cycle:** the result is discarded and no alert goes out.
- **Two cycles at the same time:** the second is ignored.
- **A failing channel or the database down when recording:** goes to the log and the rest of the cycle carries on. Alerts go out even if recording the history fails.
- **Database down when loading a component's history** (after a restart): that component sits out the cycle and is tried in the next one; the others carry on. An alert that fails (including when fetching the channels or the owner's language) does not stop the others; without the language, it goes out in English.

## HTTP check

`HttpChecker.check(url)` makes a `GET` on the component's address, with OkHttp:

- **Up:** the final response is 2xx or 3xx.
- **Down:** 4xx, 5xx, timed out (10 s), host not found, connection refused etc. The reason goes in `error`.
- **The body is not downloaded:** the response is closed as soon as the headers arrive (a large or stalled body would hold the check).
- **Redirects:** followed by hand, up to 3. More than that is "too many redirects".
- **It never throws:** any problem becomes a "down" result.

**SSRF guard** (`DefaultSsrfGuard`): Ward calls addresses people register, so it must make sure none of them points to the internal network. On Cloud Run, `http://169.254.169.254` hands out the server's own credentials. Before every request, including each redirect:

1. only `http` and `https`, with a host and no user and password in the URL;
2. the name is resolved, and the address is blocked if **any** IP is internal: loopback, private (10/8, 172.16/12, 192.168/16, fc00::/7), link-local (169.254/16, fe80::/10), CGNAT (100.64/10), multicast, reserved, `0.0.0.0`, `::` and IPv4 inside IPv6 (`::ffff:…`, `64:ff9b::…`).

**DNS rebinding closed:** the GET is made with OkHttp, which lets Ward choose who resolves names. The checker's `Dns` calls `SsrfGuard.allowedAddresses(host)`, which resolves and verifies in a single step, and OkHttp connects to exactly those IPs. There is no second DNS query, so a domain cannot answer a public IP when verified and an internal one when connecting (test `dnsThatSwitchesIpBetweenCheckAndConnectionIsBlocked`). Java's `HttpClient` does not allow this, hence OkHttp.

## Database

The tables are created by Flyway, from [V1__init.sql](src/main/resources/db/migration/V1__init.sql). Hibernate only validates (`ddl-auto=validate`).

| Table | What it stores |
|---|---|
| `users` | Who uses Ward (lowercase e-mail, name, picture, language) |
| `external_login` | Each way a user signs in: (`GITHUB`, GitHub id), (`GOOGLE`, Google id) |
| `project`, `component` | The projects and their components (the boxes on the map) |
| `status_event` | Only the status changes (down, back up) |
| `alert_channel` | Where each project sends alerts, with the encrypted target |
| `spring_session*` | The login sessions |

Expired sessions are cleaned once a day, at 4 a.m. Spring's default is every minute, which would keep Neon always awake.

## Tests

```bash
./mvnw test
```

- They start a disposable PostgreSQL in Docker (Testcontainers): Docker Desktop must be running.
- They do not use `.env`: the values live in [IntegrationTest](src/test/java/com/leonycosta/ward/support/IntegrationTest.java).
- `asUser(id)` makes the call as a signed-in user (simulated session + CSRF); `newUser()` creates one; `inPortuguese(...)` sends `Accept-Language: pt-BR`.
- English is asserted by default; every bilingual surface (errors, validation, alerts, the locale route) also has a pt-BR test.

## Diagrams

| Diagram | What it shows |
|---|---|
| [docs/folder-structure.svg](docs/folder-structure.svg) | The backend folders and what each one holds |
| [docs/package-structure.svg](docs/package-structure.svg) | The packages, the classes and who uses whom |
| [docs/flow.svg](docs/flow.svg) | The code of one check cycle, step by step, up to the Discord alert |
| [docs/routes.svg](docs/routes.svg) | Each route: file, what it does, login and data |
| [docs/erd.svg](docs/erd.svg) | The tables, the columns and the relations |

Generated by the scripts in [docs/generators](docs/generators), from the code. When the code changes, update the script and run it again (see [TOOLS.md](../TOOLS.md#python-only-for-the-diagrams)).
