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
- [The menu](#the-menu)
- [How Ward works](#how-ward-works)
- [Providers](#providers)
- [How to get a key](#how-to-get-a-key)
- [The dashboard](#the-dashboard)
- [Look](#look)

## Stack

| Part | Technology |
|---|---|
| Base | React 19, Vite 8, TypeScript |
| Routes | TanStack Router (`/sign-in`; inside the shell, `/`, `/how-it-works`, `/providers` and `/how-to-get-a-key`) |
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
├── public/favicon.svg        Ward's symbol on the browser tab (drawn on a 16 px grid)
├── docs/brand/               the symbol as files: symbol-square.svg (today), the first drawing symbol-tesseract.svg (+ its favicon) and the eye option, symbol-eye.svg
├── scripts/test.mjs          runs Vitest with the right path (see Tests)
├── vite.config.ts            plugins, proxy to Spring and test configuration
└── src/
    ├── main.tsx              turns on React Query, the router and the languages
    ├── router.tsx            the routes: /sign-in, and inside the shell / (projects), /how-it-works, /providers and /how-to-get-a-key
    ├── styles.css            Tailwind, Ward's colors, glass, buttons, background
    ├── api/
    │   ├── client.ts         every API call (CSRF, Accept-Language, 401, errors)
    │   ├── types.ts          the API shapes (they mirror the backend DTOs)
    │   └── queries.ts        queries and actions (useDashboard every 30 s, useMe, useSaveLanguage, useSaveProject,
    │                         useDeleteProject, useSaveOrder, useCheckProject, useCheckingProjects, useProviders, useCheckKey, useSaveReportMode,
    │                         useChannels, useSaveChannels, useTestChannel)
    ├── i18n/
    │   ├── en.json, pt-BR.json   every screen text
    │   ├── index.ts          starts i18next; chooseLanguage, adoptLanguage
    │   ├── language.ts       browser detection and the choice kept in localStorage
    │   └── useAccountLanguage.ts  after sign-in, puts the screen and the account on the same language
    ├── components/
    │   ├── ProjectCard.tsx   the card: summary, ↻ check now, one box per provider, ⋯ menu (Edit, Notifications, Delete)
    │   ├── SortableProjects.tsx  makes the cards draggable; reorder.ts computes the new order
    │   ├── ProviderBox.tsx   a box: the provider's name and colour, the names of the products with a problem, and opened, their warnings and resources; "checking…", "no products found", "no access"
    │   ├── StatusMark.tsx    the status mark (diamond, or a circle for "exists")
    │   ├── Totals.tsx        "6 up · 1 down", counted by provider (the colour of each box; no access = down)
    │   ├── Shell.tsx         around the signed-in pages: the side panel (logo, menu, PT | EN and photo; collapsible) and the page; no top bar. On a phone a thin bar (☰ and logo) opens the panel over the page
    │   ├── SideMenu.tsx      the menu: the pages in groups (Monitoring, How), each with an icon; the current one marked
    │   ├── Profile.tsx       the user's photo at the foot of the side panel; a click opens the profile menu above it (the name and "Sign out"; Esc or a click outside closes it)
    │   ├── LanguageSwitch.tsx  the PT | EN switch
    │   ├── status.ts         pure rules: card summary, totals, provider details translated, "12 s ago", next check
    │   ├── useNow.ts         the current time every second (so the "12 s ago" moves)
    │   ├── Modal.tsx         base of the modals (Esc, click outside, trapped focus, animation) and the form styles
    │   ├── ProjectModal.tsx  create and edit: name, description, the connected providers (↑ ↓ ×, + Provider, Replace key) and the schedule
    │   ├── ProviderKeyGuide.tsx  the guide in the project modal: the key's steps, then the key, "Check key", the problems and, for Cloudflare, the resources to tick; for Neon (a direct connection) the same with a connection string and "Check connection"
    │   ├── ResourcePicker.tsx  the checkboxes of the resources a key reaches, by product (resources.ts: the helpers)
    │   ├── ProviderTabs.tsx  one tab per provider (name, count, ← →), the same on Providers and How to get a key; tabs.ts ties a tab to its panel
    │   ├── LayerCard.tsx     a layer's card (where it comes from, title, text; layer 2 with its two kinds of product), the same on Providers and How Ward works
    │   ├── KeyInstructions.tsx  how to create a provider's read-only key: console steps, CLI commands each explained (shared by the guide and How to get a key): Google Cloud (console and gcloud), Cloudflare (dashboard only) and Neon (the SQL that creates a read-only user); keys.ts says which providers have them, which have a CLI and the guide's words by connection form
    │   ├── ConfirmDelete.tsx deletes only after typing the project name
    │   ├── NotificationsModal.tsx  the report choice; e-mail, Discord and WhatsApp (soon), with "Send test"
    │   ├── ScheduleField.tsx the "Check" section of the project modal: every N minutes or fixed times
    │   ├── ProjectNotifications.tsx  fetches the channels from the API and opens the modal
    │   ├── Brand.tsx, Background.tsx
    ├── pages/                SignIn, Dashboard (projects), HowItWorks, Providers, GetAKey
    └── test/                 setup.ts (jest-dom, English per test), data.ts (sample projects) and app.tsx (renderApp: the real routes at a path)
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
| PT \| EN switch (sign-in screen and side panel) | The person's choice, right away. Kept in `localStorage` (`ward.language`), so it survives the trip to GitHub or Google |
| After sign-in (`useAccountLanguage`) | A choice made in this browser and not yet saved → saved to the account (`PUT /api/me/locale`). Account without a language → saves the screen's. Otherwise the account wins (e.g. chosen on another device) and the screen switches to it |

- The account language is also the one Ward uses to write the reports (e-mail and Discord).
- `<html lang>` follows the language (screen readers and spell check use it).
- A provider explains a status with a `detail`: a key and its arguments (`detail.http-status` + `503`). The screen's JSON has the same `detail.*` keys as the backend (`detailText` translates it); an unknown key shows as it is.
- Adding a language: a new JSON file here (registered in `src/i18n/index.ts`) and a new `messages_<language>.properties` in the backend.

## The menu

Every signed-in page sits in the **shell** (`Shell`): a **side panel** on the left and the page; there is no top bar. The panel has, from top to bottom, the logo and name (Ward), the **menu** (`SideMenu`) and, at its foot, the PT | EN switch and the user's photo (`Profile`: a click opens the name and "Sign out"). The menu has its pages in groups, each page with an icon; the current page has a cyan bar and `aria-current`:

| Group | Page | Path |
|---|---|---|
| Monitoring | Projects | `/` |
| How | How Ward works | `/how-it-works` |
| How | Providers | `/providers` |
| How | How to get a key | `/how-to-get-a-key` |

- **Collapse:** a round handle on the panel's right edge, halfway down, shrinks the panel to its icons (its arrow turns, and the same handle opens it again): the logo alone, the page icons, PT over EN and the photo. Collapsed, each page's name is still read by screen readers and shows on hover. The choice is kept in this browser (`localStorage`, `ward.menu.collapsed`); if the browser refuses its storage, the menu just starts open.
- **Phone:** the panel hides behind the ☰ button of a thin bar (☰ and the logo, phone only) and opens over the page, always open (no collapse); choosing a page, Escape or a tap outside closes it.
- The shell also puts the screen and the account on the same language (`useAccountLanguage`), whatever the page.

## How Ward works

`/how-it-works` (`HowItWorks`) has three parts, each a section with its heading:

- **How to use Ward:** five numbered cards — create a read-only key (with a link to [How to get a key](#how-to-get-a-key)), create the project (name, description, schedule), connect the providers (+ Provider → Check key; Cloudflare's resources to tick; Neon's connection string), choose where the report goes (⋯ → Notifications; Report), read the card (colours, click the box for the warning, ↻, totals by provider). The same as the main README's [How to use Ward](../README.md#how-to-use-ward).

- **How a provider is checked:** the four steps in order, as blocks with arrows (down on a phone): inventory (a resource of the product or its API turned on; the key comes first: it says which products the project uses, and so which incidents on the status page matter) → layer 1, the provider → layer 2, your project → up. The two layers are the very cards of Providers' "How the two layers work" (`LayerCard`), layer 2 with its two kinds of product (**With a state** / **No state**); then why the order matters, what happens when a status page does not answer, what background is and what is not checked. The same as the main README's [How a provider is checked](../README.md#how-a-provider-is-checked).
- **When a check runs:** the 5-minute timer and ↻, everything at once with a time limit, the second try after 5 s, only the changes recorded, when a report goes out. The same as the main README's [When a check runs](../README.md#when-a-check-runs).
## Providers

`/providers` (`Providers`) shows what Ward watches at each provider, from the backend's catalog (`GET /api/providers`, the `catalog` of each), so a new provider appears here by itself:

- **How the two layers work**, above the tabs, the same for every provider: two cards — layer 1, the provider's public status page (an outage = red, layer 2 not read; degraded or maintenance = yellow; only the products the project uses count), and layer 2, your project read with a read-only key or connection, with its two kinds of product (**With a state**: the worst resource decides; **No state**: exists + no incident (+ billing on, at Google) = green) — and the note on background.
- A **tab per provider** (`ProviderTabs`, the same tabs as How to get a key: its name and how many products; ← → move between them). Every tab is laid out the same way: its **connection form** (status page only, read-only key, direct connection) and a link to its status page; **how that provider is checked**, in three numbered cards (finding the products — Google: the inventory, a resource or an API turned on; Cloudflare: what you tick, plus what zones bring; Neon: in the database —, layer 1 and layer 2, from `providers.byProvider.<key>` in `src/i18n`); "N with a state · M without".
- A **search** over the chosen provider's products, by name or status-page component (ignoring case and accents), with "1 of 2 products" while searching and "No product matches “…”." when nothing does; it starts empty for each provider.
- Checks that apply to every product above the table ("On every product": Google's billing off, Cloudflare's ticked resource gone).
- **Layer 2 with a state or without (every provider):** each product says **With a state** (in cyan) and the values its resources' state can take, each with a small diamond in its colour (`RUNNABLE` green, `MAINTENANCE` yellow, `FAILED` red), or **No state** and "exists + no incident + billing on = up" (`Layer2` in `Providers.tsx`; the catalog's `states`: a list, empty, or null for a provider without the division, which would show its checks instead).
- A table: **product · layer 1** (the status-page component it follows) **· layer 2** (each check with a small diamond in its colour: red stops the project, yellow is a warning, green is "exists, with no incident = up"). The check texts are `catalog.*` in `src/i18n`. Under the intro, a note says what background is: what the provider creates by itself never turns a project red.
- The menu icon: stacked layers, thin like the others.

## How to get a key

`/how-to-get-a-key` (`GetAKey`) shows how to create each provider's read-only key:

- A **tab per provider** with key instructions (`ProviderTabs`, the same tabs as Providers; `GET /api/providers`, kept by `keys.ts`): Google Cloud, Cloudflare and Neon. Neon's steps: the Neon console's SQL Editor, the SQL that creates `ward_reader` (one line, no grant: Ward reads only the catalogs every user can read; "create it with SQL, not on the Roles page"), Connect → the host, and the connection string's shape; a note says a sleeping database wakes up for each check. The chosen one shows its steps ("In the Google Cloud console", "In the Cloudflare dashboard") and, when it has one, its CLI (Google: `gcloud`; Cloudflare has none, since wrangler cannot create API tokens), where to run it and each command with what it does, plus how to send the key (in the project's window, which checks it). The console's last step says to keep the file for that window (`KeySteps onPage`), not "send it here" as in the project's guide. The key itself is never typed on this page.
- **Cloudflare's steps 2 and 3:** first **check which products the project uses** (where to look in the Cloudflare dashboard: the account's menu, then each site's SSL/TLS, Traffic and Email), then **set the permissions, all Read**: what every token needs (Zone → Zone Read; API Tokens Read — User for a token made in My Profile, Account for one made in Manage Account), and, behind "See which permission each product needs", a **table, one row per product: product · permission · kind** (Zone or Account), then "Nothing else". The table comes from `CLOUDFLARE_PERMISSIONS` in `keys.ts`; `keys.test.ts` checks it against the backend's catalog (`catalog/cloudflare.json`), so a new product's permission cannot be left out.
- **Tables that open on a click** (`KeyTable`, a `<details>` with "See …"), the same on every provider, so a long reference stays out of the way of the steps: Cloudflare — which permission each product needs; Google Cloud (in step 3) — what each role is for (Cloud Asset Viewer: the products and their state; Browser: billing); Neon (in step 2) — what Ward checks for each product (Neon Postgres, Neon Auth, Data API). The steps themselves are short orders, one action each, with no explanations.
- The steps come from `KeyInstructions`, the same component as the project modal's guide, so both always say the same.

## The dashboard

- One card per project, plus the "Add project" card. Without projects, an invitation shows.
- **Order:** drag a card to another place (mouse or touch on the whole card, after 8 px of movement, so clicks on its buttons still work; keyboard: Tab to the card, Space, arrows, Space, or Esc to cancel). The dashboard changes right away and the order is saved in the account (`PUT /api/projects/order`); if the API refuses, the cards go back and a message shows. A new project goes to the end.
- **Card:** name, description and a badge with the summary (`2 down`, else `1 warning` in yellow, else `checking` or `all up`; `nothing to check` without providers). Down = products down plus boxes that could not be read. With something down, the border turns red. The footer shows `3 providers · 7 products` and the project's own checks: `last check 4 min ago · next at 07:00` (another day: `next at Nov 22, 06:00`), `waiting for the first check · next at …`, or `nothing to check` without providers. The next time is in the project's time zone.
- **Check now** (↻ next to the ⋯, only when the project has providers): `POST /api/projects/{id}/check`. The icon spins while the API checks (up to ~15 s), then the dashboard is fetched again. It only sends a report if something went down or came back up. An error (e.g. another check still running) shows under the card's footer until the next try.
- **Boxes** (one per connected provider, stacked in the project's order) show **only the provider**: its name ("Google Cloud"), its colour and status word. Products never show as rows. When one is down or has a warning, its name appears on one line (red when down, yellow with a warning), and clicking the box itself opens it (no arrow: a button stretched over the whole box, "Show the warnings of Cloudflare", that tints the box red or yellow under the pointer): each of those products with its note — "Notice from the provider" (layer 1, the status page), "Notice in the provider" (layer 2, about the project inside the provider) or "Down" with the reason — its resources, and "background" when the provider made it by itself (never red); a second click closes it again. A box all up is just the name and "up", with nothing to click. Before its first read: "checking…"; read without products: "no products found". A provider that could not be read: red border, "no access", the reason, and its products dimmed with their last status. Otherwise its colour follows its products (`providerTone` in `status.ts`): every product up = green border and "up"; a warning and nothing down = yellow border and "warning"; a product down = red border and "down"; still checking = neutral.
- **Rows** (one per product): the status mark, only the product's name ("Google Cloud Run", never a resource such as "shop-api"), the number of resources in cyan next to the name when there are several, and on the right the status in a word (or, when down, the reason). A row with resources or a warning lights up under the pointer (a stronger tint of its own colour) and opens on click (and closes on a second click): the warning, then the resources' names.

  | Status | Mark | On the right |
  |---|---|---|
  | `UP` | solid mint diamond | "up" in mint; the provider's detail, or "ok 4 min ago", on hover |
  | `WARNING` | solid yellow diamond | "warning" in yellow; opening the row (click) shows the warning on top: "Notice from the provider" when it comes from the provider's status page (layer 1), "Warning" when it is about the project inside the provider (layer 2) (`warningParts` in `status.ts`), then the resources |
  | `DOWN` | red diamond, pulsing | the provider's detail (`HTTP 503`) |
  | `CHECKING` | cyan outline | "checking…" |

- **No arrows** for now (decided with Leony).
- **Refresh:** the data comes again every 30 s, and the "12 s ago" moves every second without calling the API. There is no global "checked" line at the top: each project runs on its own schedule.
- **Create and edit** ("+ New project", the "Add project" card or "Edit" in the ⋯ menu; a wider modal, 760 px, whose panels can shrink — `min-w-0` in `panelStyle`, since a fieldset is otherwise as wide as its longest line — so a long account truncates instead of scrolling sideways): name, description and the **Providers** panel: the connected ones in box order (↑ ↓ change the order, × removes) and "+ Provider", a small menu with the providers Ward offers (`GET /api/providers`, `useProviders`) that are not connected yet. While Ward offers none, the panel says "Providers arrive soon — Google Cloud is the first." A connected provider Ward no longer offers still shows (by name) and can be removed. **A provider that needs a key** (Google Cloud) opens a guide instead of being added: the 5 steps to create a read-only service account key in the person's own project (the Cloud Asset, Cloud Resource Manager and Cloud Billing APIs on, with a link to each; only the roles Cloud Asset Viewer and Browser, with "not Admin, Developer or Editor" in bold; a JSON key), the same as `gcloud` commands (which cannot pick a wrong role), a note for organizations (key creation blocked by default since 2024), then the key (file or pasted) and "Check key" (`POST /api/providers/{key}/validate`, `useCheckKey`). Problems show translated (`key.*`); only an accepted key can be connected, and its row shows the account and "Replace key". **Cloudflare** opens its own guide (a custom token with only Read permissions, pasted); after "Check key" the account's resources show as checkboxes by product ("Which resources does this project use?"), and Connect needs one ticked. **Neon** (a direct connection) opens its guide with the SQL steps; the words follow the provider's `connectionForm` (`guideWords` in `keys.ts`): "Paste the connection string", "Check connection", "Connection accepted: neondb · ward_reader · sa-east-1", no file input and nothing to tick. Cloudflare's row then shows the choice (`Workers: shop-loja`) and a "Resources" button, which loads what the stored token reaches (`GET /api/projects/{id}/providers/cloudflare/resources`) with the choice ticked. The request carries `providers: [{provider, credentials, resources}]`, with the key only when new or replaced and the ticked resources for Cloudflare; Ward finds the products by itself. A backend error shows in the modal, which stays open.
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
| `up` | `#9cffc8` | Product up |
| `down` | `#ff6b81` | Product down, box without access |
| `warn` | `#ffd166` | Product with a warning, yellow box and badge |

- **Symbol** (`Logo` in `Brand.tsx`, `public/favicon.svg`): a watchtower seen from above, a square guarding a diamond (from Tesseract). Shown at 26 px; on its 24 grid the square and the diamond have 1.4 px lines and the dot is small, all with the same weight; the tab icon has its own 16 px drawing (1 px lines on whole pixels, the same weight at that size) instead of the 24 px one shrunk, its square, one pixel in from the edge, holds the dark background, and outside it the icon is transparent, so no background shows around it. The first drawing and the eye option are kept in [docs/brand](docs/brand).
- Glass cards (`.glass`), pill buttons (`.btn`, `.btn-solid`), the thin background grid (`.grid-bg`), the title label (`.eyebrow`) and the gradient text (`.gradient-text`).
- **Forms** (`Modal.tsx`): a field is a line (`fieldStyle`, cyan while focused); a section is a soft rounded panel (`panelStyle`) with a small title marked by a cyan dot (`legendStyle`), so a section never looks like a field. In the project modal each connected provider is its own numbered row; in the notifications modal each channel is a panel whose border turns cyan while it is on.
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
