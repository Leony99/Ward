# Ward: frontend

Ward's screens, a SPA in React 19 + Vite. In production the build goes inside the backend's jar, so the screens and
the API share one origin (no CORS; the session cookie and CSRF just work). Every text in English and Brazilian
Portuguese.

| | |
|---|---|
| Base | React 19, Vite, TypeScript |
| Routes and data | TanStack Router; TanStack Query (the dashboard refreshes every 30 s) |
| Look | Tailwind CSS 4 (Ward's colors in `src/styles.css`), Motion, @dnd-kit (dragging the cards) |
| Languages | react-i18next (`src/i18n/en.json`, `pt-BR.json`) |
| Tests | Vitest, Testing Library, jsdom |

## How to run and test

Needs the backend on 8080 ([backend](../backend/README.md)).

```bash
npm install
npm run dev          # http://localhost:5173
npm test             # also: npm run typecheck, npm run lint, npm run build
```

Vite forwards `/api`, `/oauth2`, `/login/oauth2` and `/actuator` to Spring, keeping the host `localhost:5173` (the
sign-in callback registered on GitHub and Google).

## The pages

| Path | Page | What it shows |
|---|---|---|
| `/sign-in` | `SignIn` | GitHub and Google buttons (plain links to Spring's `/oauth2/authorization/…`) |
| `/` | `Dashboard` | One card per project: a box per provider (green, yellow or red; a click shows the products with a problem), ↻ check now, ⋯ edit, notifications, delete; drag to reorder |
| `/how-it-works` | `HowItWorks` | How to use Ward, how a provider is checked (the two layers), when a check runs |
| `/providers` | `Providers` | Per provider, from the backend's catalog: its connection form and every product, with what each layer checks |
| `/how-to-get-a-key` | `GetAKey` | Each provider's read-only key, step by step; long references behind "See …" |

The signed-in pages sit in the shell (`Shell`): a collapsible side panel with the menu, PT | EN and the profile (sign
out, sign out everywhere). The key steps (`KeyInstructions`) are the same on `/how-to-get-a-key` and in the project's
window.

**Talking to the API:** every call goes through `call()` in `src/api/client.ts` — the CSRF header on writes, the
screen's language in `Accept-Language`, a 401 back to `/sign-in`, the `ProblemDetail`'s `detail` as the error.

**Languages:** the browser's language on the first visit (any Portuguese → `pt-BR`), the PT | EN switch after that,
and the account's saved language once signed in. A provider's status `detail` is a message key the screen translates.

## Care

- **Run the tests with `npm test`**, not `npx vitest`: `scripts/test.mjs` starts Vitest from the real path (on Windows
  a lowercase `c:\` loads it twice and every test fails).
- **Every text in both JSON files**; each bilingual screen has a Portuguese test.
- **Grids in a modal use `grid-cols-1`**: otherwise wide content (code, tables) pushes past its panel.
- **A test may not import a file outside `frontend/`** (the Docker build has only this folder); see `keys.test.ts`.
- The Cloudflare permission table (`CLOUDFLARE_PERMISSIONS` in `keys.ts`) is checked against the backend's catalog.
- Respects `prefers-reduced-motion`.

## Diagrams

In [`docs/frontend/`](../docs/frontend/), generated from the code:

| Diagram | What it shows |
|---|---|
| [folder-structure.svg](../docs/frontend/folder-structure.svg) | The folders and what each one holds |
| [flow.svg](../docs/frontend/flow.svg) | The code of "create a project", from the click until the card shows |
| [routes.svg](../docs/frontend/routes.svg) | The screens: file, what they show and where the data comes from |

Ward's symbol and the options kept are in [`docs/frontend/brand/`](../docs/frontend/brand/).
