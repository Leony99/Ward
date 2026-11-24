# Ward: backend

Ward's API, sign-in, component checks and reports, in Java 21 + Spring Boot 4.1. In production, this same app also serves the screens (the `frontend/` SPA, built into the jar).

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
- [Ticks, schedules and reports](#ticks-schedules-and-reports)
- [HTTP check](#http-check)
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
| `WARD_INTERNAL_KEY` | Key of the `X-Ward-Key` header on `POST /internal/check` (sent by the Cloud Scheduler job). Required |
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

- **Errors carry a key, not a text:** `NotFoundException`, `RuleViolationException`, `ConflictException`, `DeliveryFailedException` and the 401 for a deleted account extend `LocalizedException` (HTTP status + message key + arguments). `ErrorHandler` turns the key into the text in the request language, e.g. `error.component.blocked-url` with the component name.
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
| `GET /api/projects` | yes | The dashboard: `{projects: [{id, name, description, components: [...], schedule, reportMode, lastCheckAt, nextCheckAt}]}` |
| `POST /api/projects` | yes | Creates a project with its components (201) |
| `PUT /api/projects/order` | yes | The order of the cards, after a drag: `{"ids": [...]}` with each of the user's projects exactly once (204; 400 otherwise). A new project goes to the end |
| `PUT /api/projects/{id}` | yes | Replaces name, description, components and schedule (200) |
| `PUT /api/projects/{id}/report-mode` | yes | When the report goes out: `{"reportMode": "CHANGES" \| "ALWAYS"}` (200 with the project) |
| `POST /api/projects/{id}/check` | yes | "Check now": runs the project's checks right away, with the usual retry, and answers when they are done (204). Waits for a running tick first; 400 if no component has an address; 409 if a tick kept running for over 60 s; 404 for someone else's project |
| `DELETE /api/projects/{id}` | yes | Deletes the project, its components, history and channels (204) |
| `GET /api/projects/{id}/channels` | yes | The project's 3 channels: `[{type, active, maskedTarget, available}]` |
| `PUT /api/projects/{id}/channels` | yes | Saves the channels: `[{type, active, target}]` |
| `POST /api/projects/{id}/channels/{EMAIL\|DISCORD}/test` | yes | Sends a test message (204; 400 if the channel is off; 502 if the channel refuses) |
| `POST /internal/check` | key | A tick: runs the due projects. Requires the `X-Ward-Key` header; without it, 401. Answers `{"ran": true, "projects": n}` (or `{"ran": false}` if another tick was still running) |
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
| Interval outside 15, 30, 60, 120, 360, 720 | 400: "Choose one of the intervals…" |
| 0 or more than 6 daily times, a repeated one, or minutes not in steps of 5 | 400: "Choose 1 to 6 different times, in steps of 5 minutes." |
| Unknown time zone | 400: "Unknown time zone." |

**Project and components (request):**

```json
{
  "name": "Pack",
  "description": "Clothing store",
  "components": [
    { "id": null, "name": "Site", "providerLabel": "Cloudflare Workers", "url": "https://pack-loja.pack-frontend.workers.dev" },
    { "id": null, "name": "PostgreSQL", "providerLabel": "Neon", "url": null }
  ],
  "schedule": { "type": "DAILY", "intervalMinutes": null, "dailyTimes": ["06:00", "18:00"], "timeZone": "America/Sao_Paulo" }
}
```

- The list order is the order of the boxes (and arrows) on the card.
- On `PUT`, a component with an `id` stays the same one; without `id` it is new; one that is not sent is deleted.
- Empty or null `url`: the component is "unmonitored".
- `schedule`: `INTERVAL` with `intervalMinutes`, or `DAILY` with `dailyTimes`; the other field is ignored. `timeZone` comes from the browser. A new or migrated project: every 60 min, `America/Sao_Paulo`.
- Each component in the response carries `status` (`UP`, `DOWN`, `UNMONITORED`, `CHECKING`), `httpStatus`, `latencyMs`, `error` and `checkedAt`. The project carries `reportMode`, `lastCheckAt` (its last run since Ward started) and `nextCheckAt` (its next time; null without any address).

## Packages

| Package | What it holds |
|---|---|
| `auth` | `SecurityConfig` (access rules), `ExternalLoginService` (who may sign in and account linking), `GithubUserService` (GitHub), `GoogleUserService` (Google), `CurrentUser` (reads the signed-in user's id), `LoginFailureHandler` (where the screen goes back to if sign-in fails) |
| `user` | `User`, `ExternalLogin`, repositories and `MeController` (`/api/me`, `/api/me/locale`) |
| `project` | `Project`, `Component`, `Schedule` (the times of a project, aligned to the clock), `ScheduleType`, `ReportMode`, `ProjectService` (rules: owner, component limit, SSRF, schedule), `ProjectController`, the DTOs and the `ProjectChanged` event |
| `config` | `ErrorHandler` (`ProblemDetail` responses in the request language), `LocalizedException` and its `NotFoundException` (404), `RuleViolationException` (400) and `ConflictException` (409), `Languages` (en and pt-BR), `SpaController` (serves the screens), `HttpClients` (10 s timeout on calls to GitHub, Resend and Discord) |
| `alert` | `AlertChannel` and `ChannelService` (each project's channels), `AlertService` (sends a project's report), `Report`/`ReportLine` (how a run went), `ReportPolicy` (whether it goes out), `AlertText` (the text, in the owner's language), `Notice` (title + lines + tone), `Notifier` with `EmailNotifier` (Resend) and `DiscordNotifier` (webhook) |
| `crypto` | `Encryptor` (AES-GCM) and `CryptoConfig` (reads the master key) |
| `check` | `CheckService` (the tick), `DueProjects` (who runs on a tick), `StatusRule` (up, down, what changed), `CurrentState` (status and last runs in memory), `MonitoredComponentCache` (monitored projects in memory), `Checker` and `HttpChecker` (the GET), `SsrfGuard`, `StatusEvent` (history of changes), `CheckController` (`/internal/check`), `ScheduledCheck` (the local profile's own tick, every minute) |

## Alert channels

Each project chooses where its report goes:

| Channel | Target | Rules |
|---|---|---|
| E-mail | An e-mail; empty = the account e-mail | Sent through the Resend API |
| Discord | The URL of the channel's webhook | Only accepts `https://discord.com/api/webhooks/...` (or `discordapp.com`, the `ptb.` and `canary.` test builds and an optional `?thread_id=`) |
| WhatsApp | — | Shows with `available: false` and cannot be turned on (soon) |

- **Encrypted targets:** stored in the database with AES-GCM (`Encryptor`), with the master key outside the code. The Discord webhook works like a password (whoever has the URL can post in the channel), so the API only returns its end (`…/xyz_9`).
- **Editing without resending the webhook:** a null `target` keeps what is already saved.
- **Report text:** see [Ticks, schedules and reports](#ticks-schedules-and-reports). The channel test sends `Alert test — Pack` (or `Teste de alerta — Pack`).
- **Failures:** a channel that refuses or does not answer within 10 s becomes a `DeliveryFailedException`, without exposing the target.

## The screens inside Spring

In production, the frontend build lives in `src/main/resources/static/` (the [Dockerfile](../Dockerfile) copies it there). Spring serves those files by itself: `/` returns `index.html` and `/assets/...` returns the `.js` and `.css`.

React routes, like `/sign-in`, are not files. On an F5 on them, `SpaController` returns `index.html` and React shows the right screen. It only applies to single-level paths without a dot. Spring's paths (`api`, `oauth2`, `login`, `internal`, `actuator`, `error`) never become a screen: a missing `/api/...` gives 401 or 404 in JSON.

## Ticks, schedules and reports

A **tick** is one call to `POST /internal/check`: the Cloud Scheduler job `ward-check` makes one every 5 minutes in production, and `ScheduledCheck` every minute in the `local` profile (`ward.check.scheduled=true`). `CheckService.tick()`:

1. Takes the monitored projects from `MonitoredComponentCache` (schedule, report mode and the components with an address, in box order): an in-memory list, reloaded when a project changes and, as a safety net, every 6 h.
2. Picks the due ones (`DueProjects`):

   | Reason | When |
   |---|---|
   | `SCHEDULED` | one of its times is between the previous tick and now (at most 15 min back; the first tick after a start looks 5 min back) |
   | `SAVED` | it was created or edited since the last tick (also a change of report mode) |
   | `WARMUP` | one of its components has no status in memory (Ward just started) |

   Outside the ticks, the card's "check now" button (`POST /api/projects/{id}/check`) runs one project right away with the reason `MANUAL`. It shares the tick's lock: it waits for a running tick, and a tick that arrives meanwhile is ignored (the next tick's window reaches back, so no time is lost).

3. Runs them **at the same time**, each in a virtual thread. Inside a project, every component is checked at the same time; the ones that failed get **one more attempt** after `ward.check.retry-delay` (5 s), still in the same tick.
4. Applies the `StatusRule`, keeps the new state in `CurrentState` and records **only the changes** in the database.
5. Sends **one report per project**, if the `ReportPolicy` says so, through the project's active channels, in the owner's language.

**Schedule** (`Schedule`): every 15, 30, 60, 120, 360 or 720 minutes counted from midnight in the project's time zone (all of them divide 24 h), or 1 to 6 fixed times a day, in steps of 5 minutes (the tick's step). Daylight saving: a time that does not exist that day is skipped; one that happens twice runs once. A time that falls while Ward is down is skipped.

**Status rule** (`StatusRule`), per component and per run:

| First attempt | Retry | Status | Change |
|---|---|---|---|
| up | — | `UP` | `CAME_BACK` if the last record was `DOWN` |
| fails | up | `UP` (a blip: nothing is reported) | same as above |
| fails | fails | `DOWN` (`downSince` = the first failure) | `WENT_DOWN` if the last record was `UP`, or if it is the component's first record |

`status_event` gets a row only on a change, or on the component's first record. After a restart, the state comes from the last event for the **current address**, so a restart during an outage does not report it again.

**Reports** (`ReportPolicy`):

| Run | `CHANGES` (default) | `ALWAYS` |
|---|---|---|
| a component went down or came back up | sends | sends |
| scheduled, nothing changed | — | sends |
| just saved, warming up or "check now", nothing changed | — | — |

```
Pack — API is down · check of 06:00            (pt-BR: Pack — API fora do ar · checagem das 06:00)
✕ API · https://pack-api…/actuator/health/liveness · HTTP 503 · down since Nov 21, 05:00
✓ Site · 200 · 180 ms
Dashboard: https://ward-….run.app
```

- The title only states the status: one changed component is named (`API is down`, `API is up`); otherwise `all up` or `1 down`. The time is the slot's, in the project's time zone.
- Lines: the changed components, then the down ones, then the up ones (box order inside each group). A component that came back adds `was down for 2 h 0 min`. Components without an address are left out.
- Discord colors the card by the tone: red if something is down, mint if everything is up, cyan for the channel test.

**Connection pool:** `minimum-idle=0` and a 1 min `idle-timeout` in Hikari. An idle connection is closed, so nothing keeps Neon awake between uses.

**Why the status lives in memory:** writing on every tick would keep Ward's Neon always awake (it only sleeps after 5 min without use) and spend the free quota. With memory, the database is only touched when something changes, when a project is edited, when someone uses the dashboard and on the first tick after a start. That is why Ward's Cloud Run runs with **at most 1 instance**: two would have different memories.

**Cases the tick handles:**

- **Ward restarted during an outage:** the last event is `DOWN`, so it does not report "down" again; when the component comes back, the report says it is up, with the downtime.
- **Address changed:** that component's state starts over, and the new address does not inherit the old one's outage (events keep the URL).
- **Component or project removed, even in the middle of a tick:** the result is discarded, nothing is reported, and the project's "last check" leaves memory.
- **Two ticks at the same time:** the second is ignored (`{"ran": false}`).
- **One project failing** (a channel that refuses, the channels or the owner's language unreadable, the database down when recording): goes to the log, and the other projects carry on. The report goes out even if recording the history fails; without the language, it goes out in English.
- **Database down when loading a component's history** (after a restart): that component sits out the run and is tried in the next one; the others carry on.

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

The tables are created by Flyway, from [V1__init.sql](src/main/resources/db/migration/V1__init.sql); [V2__check_schedules.sql](src/main/resources/db/migration/V2__check_schedules.sql) adds each project's schedule and report mode, and [V3__project_position.sql](src/main/resources/db/migration/V3__project_position.sql) the order of the cards. Hibernate only validates (`ddl-auto=validate`).

| Table | What it stores |
|---|---|
| `users` | Who uses Ward (lowercase e-mail, name, picture, language) |
| `external_login` | Each way a user signs in: (`GITHUB`, GitHub id), (`GOOGLE`, Google id) |
| `project`, `component` | The projects (with their schedule and report mode) and their components (the boxes on the map) |
| `status_event` | Only the status changes (down, back up) |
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
