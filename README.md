# Ward

Ward watches applications through their providers. Each project is a card with one box per provider it runs on
(Google Cloud, Cloudflare, Neon), and Ward reads, with keys that can only read, every product the project uses there
and whether it works now: green, yellow or red. Reports go by e-mail or Discord. Unlike an uptime checker, it shows
the **architecture**, not just "is it up?". Screens and reports in English and Brazilian Portuguese.

- **In production:** [ward-833046235715.us-central1.run.app](https://ward-833046235715.us-central1.run.app) (sign-in by invitation)

## The parts

| Folder | What it is | Stack | Runs on |
|---|---|---|---|
| [`backend/`](backend/README.md) | The API: sign-in, projects, the checks of each provider, the history and the reports. In production it also serves the screens | Java 21, Spring Boot 4.1, PostgreSQL 18, Flyway | Google Cloud Run + Neon |
| [`frontend/`](frontend/README.md) | The screens: sign-in, the project cards, how Ward works, the providers and the key guides | React 19, Vite, TypeScript, TanStack Router and Query, Tailwind 4 | Inside the backend's jar |
| [`google-cloud/`](google-cloud/README.md) | Production: `setup.sh`, which built everything on Google Cloud, the costs and the clock (Cloud Scheduler) | `gcloud` | Google Cloud |
| [`.github/`](.github/workflows/README.md) | The CI/CD: tests, the image and its scan, the deploy | GitHub Actions | GitHub |

## How to run

Needs Java 21+, Node.js 22+ and Docker Desktop.

```bash
cd backend
cp .env.example .env          # fill in the values
docker compose up -d db       # the database, on port 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
./mvnw test                   # Docker Desktop must be open

cd ../frontend
npm install
npm run dev                   # http://localhost:5173, with the local API
npm test
```

To turn the database off and keep its data: `docker compose stop`.

## CI/CD

On every push, GitHub Actions tests both parts, builds the single image (screens + API in one jar) and scans it with
Trivy. On a push to `main`, it deploys that very image to Cloud Run, signing in to Google Cloud without a stored key.
Details in the [CI/CD README](.github/workflows/README.md).

## Documentation

Besides the READMEs and [`AGENTS.md`](AGENTS.md) (the context for an AI to carry on the work), everything is in
[`docs/`](docs/):

| Document | What it shows |
|---|---|
| [`architecture.svg`](docs/architecture.svg) | The whole project in one picture: Ward's code, where it runs, the services it uses and the providers it watches |
| [`SECURITY.md`](docs/SECURITY.md) | Each attack stopped, the defense and where it is in the code, and the known limits |
| [`TOOLS.md`](docs/TOOLS.md) | The external tools of each part and how to use them without installing |
| [`docs/backend/`](docs/backend/) | The API's diagrams: tables (ERD), packages, folders, routes and the flow of one tick |
| [`docs/frontend/`](docs/frontend/) | The screens' diagrams: folders, routes and the flow of creating a project; the symbol in `brand/` |
| [`docs/google-cloud/`](docs/google-cloud/) | Production on Google Cloud and Neon |

## Next steps

- [x] MVP: projects, schedules, reports by e-mail and Discord, sign-in with GitHub and Google
- [x] Providers Google Cloud, Cloudflare and Neon, with read-only keys and the two-layer check
- [x] In production, with CI/CD, Trivy and a security review
- [ ] **Next:** more providers (Vercel, Supabase, AWS, Azure…)
- [ ] Arrows between services (Workers → Cloud Run); WhatsApp and Telegram reports
- [ ] Several accounts and a public status page per project; plans and payment only if there is interest

## Author

**Leony Costa**
