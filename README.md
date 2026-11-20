# Ward

Ward watches applications. You sign in with GitHub or Google, see your projects as cards and, inside each card, the components of the architecture (e.g. Cloudflare → Cloud Run → Neon), linked by arrows, each with its status. When a component goes down, Ward alerts through the channels chosen for that project (e-mail, Discord; WhatsApp soon).

What sets it apart from tools like UptimeRobot is showing the **architecture**, not just "is it up?".

The screens and the alerts speak **English and Brazilian Portuguese**: the browser language decides on the first visit, a PT | EN switch changes it, and the choice is saved in the account. The code, the database, the API and these documents are in English.

> Under construction: MVP. Design in [docs/superpowers/specs/2026-11-19-ward-mvp-design.md](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) and plan in [docs/superpowers/plans/2026-11-19-ward-mvp.md](docs/superpowers/plans/2026-11-19-ward-mvp.md) (both written in Portuguese, before the project moved to English). The move to English and the two languages: [design](docs/superpowers/specs/2026-11-19-english-i18n-design.md) and [plan](docs/superpowers/plans/2026-11-19-english-i18n.md).

## Contents

- [Stack](#stack)
- [Structure](#structure)
- [Languages](#languages)
- [How to run](#how-to-run)
- [Tests](#tests)
- [Docker image](#docker-image)
- [CI](#ci)
- [Documents](#documents)

## Stack

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (Web MVC, Security, OAuth2 Client, Data JPA, Validation, Session JDBC, Actuator), OkHttp (the check's GET) |
| Database | PostgreSQL 18 (Neon in production), migrations with Flyway |
| Backend tests | JUnit, Mockito, MockMvc, Testcontainers, MockWebServer |
| Frontend | React 19, Vite, TypeScript, TanStack Router and Query, Tailwind 4, Motion, react-i18next |
| Frontend tests | Vitest, Testing Library |
| Production | A single service on Google Cloud Run (`southamerica-east1`), with Cloud Scheduler triggering the check every minute |

## Structure

```
Ward/
├── README.md           this file
├── TOOLS.md            external tools (Docker Desktop, gcloud, Python for the diagrams)
├── Dockerfile          the single image: screens + API in one jar
├── .github/workflows/  CI (tests, CodeQL, image and Trivy)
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

The copy into `static/` only happens inside the build: in the project, `frontend/` and `backend/` stay separate, and `backend/src/main/resources/static/` stays empty (it is in `.gitignore`). Development does not change: Vite on 5173, Spring on 8080.

## CI

[.github/workflows/ci-cd.yml](.github/workflows/ci-cd.yml), on every push and pull request to `main`:

| Job | What it does |
|---|---|
| `backend` | `./mvnw test` (Testcontainers uses the Docker of GitHub's machine) |
| `frontend` | `npm run typecheck`, `npm test` and `npm run build` |
| `codeql` | Security analysis of the Java and the TypeScript (`security-extended`) |
| `docker` | Builds the image and runs Trivy (fails on critical and high vulnerabilities that already have a fix) |

Third-party actions are pinned to the commit SHA. The Cloud Run deploy comes in the production stage.

## Documents

| Document | Content |
|---|---|
| [Backend](backend/README.md) | API, sign-in, checks, alerts, languages, routes and database |
| [Frontend](frontend/README.md) | Screens, how they talk to the API, languages and the look |
| [External tools](TOOLS.md) | Docker Desktop, gcloud and Python (diagrams): what they are for, install, use and remove |
| [MVP design](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) | What the MVP does and why (in Portuguese) |
| [MVP plan](docs/superpowers/plans/2026-11-19-ward-mvp.md) | The implementation tasks (in Portuguese) |
| [English and languages design](docs/superpowers/specs/2026-11-19-english-i18n-design.md) | The move to English and the bilingual screens and alerts |
| [English and languages plan](docs/superpowers/plans/2026-11-19-english-i18n.md) | Its tasks |
| [Visual sketch](docs/sketch/ward-sketch.html) | The approved screens (open in the browser; drawn in Portuguese, before the languages) |

**Diagrams** (generated by the scripts in `*/docs/generators`, from the code; to update them, see [TOOLS.md](TOOLS.md#python-only-for-the-diagrams)):

| Diagram | Backend | Frontend |
|---|---|---|
| Folder structure | [folder-structure.svg](backend/docs/folder-structure.svg) | [folder-structure.svg](frontend/docs/folder-structure.svg) |
| Code flow | [flow.svg](backend/docs/flow.svg): one check cycle, from the Scheduler call to the Discord alert | [flow.svg](frontend/docs/flow.svg): creating a project, from the click to the card |
| Routes | [routes.svg](backend/docs/routes.svg) | [routes.svg](frontend/docs/routes.svg) |
| Database (ERD) | [erd.svg](backend/docs/erd.svg) | — |
| Packages and classes | [package-structure.svg](backend/docs/package-structure.svg) | — |
