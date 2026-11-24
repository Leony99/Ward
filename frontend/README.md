# Ward: frontend

Ward's screens: sign-in and the dashboard with the project cards. It is a SPA (React + Vite). In production, the build goes inside the Spring Boot jar, which serves the screens and the API on the same origin. Every text exists in English and Brazilian Portuguese.

## Contents

- [Diagrams](#diagrams)
- [Stack](#stack)
- [How to run](#how-to-run)
- [Tests](#tests)
- [Structure](#structure)
- [How the screen talks to the API](#how-the-screen-talks-to-the-api)
- [Languages](#languages)
- [The dashboard](#the-dashboard)
- [Look](#look)

## Stack

| Part | Technology |
|---|---|
| Base | React 19, Vite 8, TypeScript |
| Routes | TanStack Router (`/sign-in` and `/`) |
| API data | TanStack Query (cache and automatic refresh) |
| Languages | i18next + react-i18next (`src/i18n/en.json` and `pt-BR.json`) |
| Style | Tailwind CSS 4, with Ward's colors in `@theme` (`src/styles.css`) |
| Animation | Motion (cards coming in and status changes) |
| Drag and drop | @dnd-kit (changing the order of the cards; mouse, touch and keyboard) |
| Fonts | Syne (titles) and Manrope (text), via `@fontsource` |
| Tests | Vitest, Testing Library, jsdom |

## How to run

Needs the backend running on 8080 (see [backend/README.md](../backend/README.md)).

```bash
npm install
npm run dev          # http://localhost:5173
```

Vite forwards the paths `/api`, `/oauth2`, `/login/oauth2` and `/actuator` to Spring (8080). That way the browser sees a single origin, and the session cookie and CSRF work without CORS. `changeOrigin: false` keeps the host `localhost:5173`, which is the callback address registered on GitHub and Google.

| Command | What it does |
|---|---|
| `npm run dev` | Development server |
| `npm test` | Runs the tests once |
| `npm run test:watch` | Tests in watch mode |
| `npm run typecheck` | Checks the types (TypeScript) |
| `npm run build` | Builds `dist/` (which the Dockerfile puts inside the jar) |

## Tests

```bash
npm test
```

`npm test` calls `scripts/test.mjs`, not Vitest directly. On Windows, when the folder is opened as `c:\...` (lowercase letter, as VS Code sometimes does), Node loads Vitest twice and every test fails with *"Vitest failed to find the current suite"*. The script starts Vitest from the real path (`C:\...`).

Every test starts in English with nothing saved in the browser (`src/test/setup.ts`); the tests of each bilingual screen also check the Portuguese version.

## Structure

```
frontend/
├── index.html
├── public/favicon.svg        Ward's logo
├── scripts/test.mjs          runs Vitest with the right path (see Tests)
├── vite.config.ts            plugins, proxy to Spring and test configuration
└── src/
    ├── main.tsx              turns on React Query, the router and the languages
    ├── router.tsx            the routes: /sign-in and /
    ├── styles.css            Tailwind, Ward's colors, glass, buttons, background
    ├── api/
    │   ├── client.ts         every API call (CSRF, Accept-Language, 401, errors)
    │   ├── types.ts          the API shapes (they mirror the backend DTOs)
    │   └── queries.ts        queries and actions (useDashboard every 30 s, useMe, useSaveLanguage, useSaveProject,
    │                         useDeleteProject, useSaveOrder, useCheckProject, useCheckingProjects, useSaveReportMode,
    │                         useChannels, useSaveChannels, useTestChannel)
    ├── i18n/
    │   ├── en.json, pt-BR.json   every screen text
    │   ├── index.ts          starts i18next; chooseLanguage, adoptLanguage
    │   ├── language.ts       browser detection and the choice kept in localStorage
    │   └── useAccountLanguage.ts  after sign-in, puts the screen and the account on the same language
    ├── components/
    │   ├── ProjectCard.tsx   the card: summary, ↻ check now, components linked by arrows, ⋯ menu (Edit, Notifications, Delete)
    │   ├── SortableProjects.tsx  makes the cards draggable; reorder.ts computes the new order
    │   ├── ComponentNode.tsx a box on the map (status, provider, name, latency or error)
    │   ├── Arrow.tsx         the link between two components (flow, broken or neutral)
    │   ├── StatusMark.tsx    the status diamond
    │   ├── Totals.tsx        "4 up · 1 down · 1 unmonitored"
    │   ├── TopBar.tsx        logo, PT | EN, user and "Sign out"
    │   ├── LanguageSwitch.tsx  the PT | EN switch
    │   ├── status.ts         pure rules: arrow style, card summary, totals, "12 s ago", next check, check reasons
    │   ├── useNow.ts         the current time every second (so the "12 s ago" moves)
    │   ├── Modal.tsx         base of the modals (Esc, click outside, trapped focus, animation) and the form styles
    │   ├── ProjectModal.tsx  create and edit: name, description, components (↑ ↓ ×, up to 10) and the schedule
    │   ├── ConfirmDelete.tsx deletes only after typing the project name
    │   ├── NotificationsModal.tsx  the report choice; e-mail, Discord and WhatsApp (soon), with "Send test"
    │   ├── ScheduleField.tsx the "Check" section of the project modal: every N minutes or fixed times
    │   ├── ProjectNotifications.tsx  fetches the channels from the API and opens the modal
    │   ├── Brand.tsx, Background.tsx
    ├── pages/                SignIn, Dashboard
    └── test/                 setup.ts (jest-dom, English per test) and data.ts (sample projects for the tests)
```

## How the screen talks to the API

Everything goes through `call(method, path, body?)` in [src/api/client.ts](src/api/client.ts):

- **Session:** the session cookie goes along by itself (same origin).
- **CSRF:** on `POST`, `PUT` and `DELETE`, the value of the `XSRF-TOKEN` cookie (which Spring hands out) goes back in the `X-XSRF-TOKEN` header. Without it Spring answers 403.
- **Language:** the `Accept-Language` header carries the screen language, so the backend answers errors in it.
- **401:** the session ended; the screen goes to `/sign-in`.
- **Errors:** the backend answers with `ProblemDetail`; the `detail` becomes the `ApiError` message, which the screen shows.

**Sign-in:** the buttons on `/sign-in` are plain links to `/oauth2/authorization/github` and `/oauth2/authorization/google`. Spring handles the round trip with the provider and sends the browser back to `/` already signed in. If the account may not sign in, it comes back to `/sign-in?error=unauthorized` ("This account does not have access to Ward."); if the person cancels or the provider fails, to `/sign-in?error=login-failed` ("Could not sign in. Try again.").

## Languages

Every text on the screens comes from [src/i18n/en.json](src/i18n/en.json) or [src/i18n/pt-BR.json](src/i18n/pt-BR.json), through `useTranslation()`: `t('dashboard.title')` → "Your projects" / "Seus projetos".

| Moment | What decides the language |
|---|---|
| First visit | The browser's preferred language: any Portuguese (`pt`, `pt-PT`, `pt-BR`) → `pt-BR`; anything else → `en` |
| PT \| EN switch (sign-in screen and top bar) | The person's choice, right away. Kept in `localStorage` (`ward.language`), so it survives the trip to GitHub or Google |
| After sign-in (`useAccountLanguage`) | A choice made in this browser and not yet saved → saved to the account (`PUT /api/me/locale`). Account without a language → saves the screen's. Otherwise the account wins (e.g. chosen on another device) and the screen switches to it |

- The account language is also the one Ward uses to write the reports (e-mail and Discord).
- `<html lang>` follows the language (screen readers and spell check use it).
- The checker's reasons (`timed out`, `host not found`…) arrive in English and are translated by the `checkError.*` keys; an unknown reason shows as it is.
- Adding a language: a new JSON file here (registered in `src/i18n/index.ts`) and a new `messages_<language>.properties` in the backend.

## The dashboard

- One card per project, plus the "Add project" card. Without projects, an invitation shows.
- **Order:** drag a card to another place (mouse or touch on the whole card, after 8 px of movement, so clicks on its buttons still work; keyboard: Tab to the card, Space, arrows, Space, or Esc to cancel). The dashboard changes right away and the order is saved in the account (`PUT /api/projects/order`); if the API refuses, the cards go back and a message shows. A new project goes to the end.
- **Card:** name, description and a badge with the summary (`2 down`, `all up`, `checking` or `unmonitored`). With a component down, the border turns red. The footer shows the project's own checks: `last check 4 min ago · next at 07:00` (another day: `next at Nov 22, 06:00`), `waiting for the first check · next at …`, or `nothing to check` without any address. The next time is in the project's time zone.
- **Check now** (↻ next to the ⋯, only when some component has an address): `POST /api/projects/{id}/check`. The icon spins while the API checks (up to ~15 s), then the dashboard is fetched again. It only sends a report if something went down or came back up. An error (e.g. another check still running) shows under the card's footer until the next try.
- **Components:** stacked in order, each with the status diamond:

  | Status | Diamond | On the right |
  |---|---|---|
  | `UP` | solid mint | latency and `HTTP 200` |
  | `DOWN` | red, pulsing | `HTTP 503` (or the error) and how long ago |
  | `UNMONITORED` | grey outline, dashed box | "unmonitored" |
  | `CHECKING` | cyan outline | "checking…" |

- **Arrows:** a cyan pulse running down when both components are up; dashed red when the one below is down; grey otherwise.
- **Refresh:** the data comes again every 30 s, and the "12 s ago" moves every second without calling the API. There is no global "checked" line at the top: each project runs on its own schedule.
- **Create and edit** ("+ New project", the "Add project" card or "Edit" in the ⋯ menu): name, description and the components, each with a name, a provider (free text, with suggestions) and an address. The ↑ ↓ buttons change the order, × removes; up to 10 components. Components that already existed keep their id. A backend error (e.g. blocked address) shows in the modal, which stays open.
- **Check** (in the same modal, `ScheduleField`): `Every [1 hour ▾]` (15 min, 30 min, 1, 2, 6 or 12 hours) or `Every day at [06:00] [+ time]` (1 to 6 times, 5-minute steps, × removes one). Switching keeps what was filled in the other option. The time zone is the browser's, sent on every save. A new project: every hour.
- **Delete** ("Delete" in the ⋯ menu): asks to type the project name before enabling the button.
- After saving or deleting, the dashboard is fetched again.
- **Notifications** ("Notifications" in the ⋯ menu):
  - **Report:** "Only when something goes down or comes back up" or "After every scheduled check"; saved (`PUT /api/projects/{id}/report-mode`) only when it changed.
  - One switch per channel:
  - **E-mail:** starts with the current target (the account's, if none was chosen). Unchanged, the saved target is kept; empty goes back to the account e-mail.
  - **Discord:** the screen never receives the whole webhook, only its end as a hint (`saved: …/abc123`). Empty field = keep the saved one.
  - **WhatsApp:** shows off, with the "soon" badge.
  - **Send test:** only on channels already saved as active (the test uses what is saved); shows "sent ✓" or the channel's error.

## Look

Based on the Tesseract project (`Projects/Ideas/(Frontend)Tesseract`), following the approved sketch in [docs/sketch/ward-sketch.html](../docs/sketch/ward-sketch.html):

| Token (Tailwind) | Color | Use |
|---|---|---|
| `night` | `#05050a` | Background |
| `ink` / `soft` / `muted` | `#ecebf3` / `#c3c0d2` / `#8b88a0` | Texts |
| `cyan` | `#62f0ff` | Highlight, focus, logo |
| `violet` | `#8f76ff` | Title gradient |
| `up` | `#9cffc8` | Component up |
| `down` | `#ff6b81` | Component down |
| `idle` | `#8b88a0` | Component unmonitored |

- Glass cards (`.glass`), pill buttons (`.btn`, `.btn-solid`), the thin background grid (`.grid-bg`), the title label (`.eyebrow`) and the gradient text (`.gradient-text`).
- **Forms** (`Modal.tsx`): a field is a line (`fieldStyle`, cyan while focused); a section is a soft rounded panel (`panelStyle`) with a small title marked by a cyan dot (`legendStyle`), so a section never looks like a field. In the project modal each component is its own numbered panel; in the notifications modal each channel is a panel whose border turns cyan while it is on.
- Everything clickable shows the hand cursor (a rule in `@layer base`: Tailwind 4 leaves buttons with the arrow).
- These classes live in `@layer components`, and the base styles in `@layer base`. That way, a Tailwind class on the element (e.g. `text-down` on a `.btn`) can change them. Outside a layer, they would always win.
- No Tesseract 3D scene: on a dashboard, it would get in the way of reading.
- Respects `prefers-reduced-motion`.

## Diagrams

| Diagram | What it shows |
|---|---|
| [docs/folder-structure.svg](docs/folder-structure.svg) | The frontend folders and what each one holds |
| [docs/flow.svg](docs/flow.svg) | The code of "create a project", from the click until the card shows |
| [docs/routes.svg](docs/routes.svg) | The screens: file, what they show and where the data comes from |

Generated by the scripts in [docs/generators](docs/generators), from the code. When the code changes, update the script and run it again (see [TOOLS.md](../TOOLS.md#python-only-for-the-diagrams)).
