# Ward — English codebase and bilingual UI

Date: 2026-11-19. Status: **approved by Leony on 2026-11-19**.

## Intent

Leony wants the whole project in English (portfolio for international roles, and a future SaaS), except what the user reads: the screens and the alert messages, which must exist in **Portuguese and English** and follow the user's language automatically.

## Scope

**In English (one language, no translation):**

- Code: packages, classes, methods, variables, tests and comments.
- Database: tables and columns (V1 is rewritten; there is no production database yet).
- API: routes, JSON fields, enum values, headers and configuration properties/env vars.
- Documentation: READMEs, the tools document and the SVG diagrams.

**Bilingual (pt-BR and en):**

- Screens (sign-in and dashboard, including modals).
- Alerts (e-mail and Discord).
- API error messages shown on screen (ProblemDetail `detail`).

**Not translated (historical records):** the MVP spec and plan in `docs/superpowers/` (2026-11-19-ward-mvp-*), and the executor ledger.

## Naming

| Before | After |
|---|---|
| packages `auth, usuario, projeto, verificacao, alerta, cripto, config` | `auth, user, project, check, alert, crypto, config` |
| "parte" (a box of the map) | `Component` (table `component`) |
| tables `usuario, login_externo, projeto, parte, evento_status, canal_alerta` | `users, external_login, project, component, status_event, alert_channel` |
| status `NO_AR, FORA, SEM_VERIFICACAO, VERIFICANDO` | `UP, DOWN, UNMONITORED, CHECKING` |
| alert types `CAIU, VOLTOU, TESTE` | `DOWN, RECOVERED, TEST` |
| `/api/eu`, `/api/sair`, `/api/projetos`, `/api/projetos/{id}/alertas`, `/interno/verificar` | `/api/me`, `/api/logout`, `/api/projects`, `/api/projects/{id}/channels`, `/internal/check` |
| screen routes `/entrar`, `?erro=nao-autorizado`, `?erro=falha-no-login` | `/sign-in`, `?error=unauthorized`, `?error=login-failed` |
| header `X-Ward-Chave` | `X-Ward-Key` |
| env `WARD_EMAILS_PERMITIDOS, WARD_CHAVE_MESTRA, WARD_CHAVE_INTERNA, WARD_EMAIL_REMETENTE, WARD_URL_PAINEL` | `WARD_ALLOWED_EMAILS, WARD_MASTER_KEY, WARD_INTERNAL_KEY, WARD_EMAIL_SENDER, WARD_DASHBOARD_URL` |

The tools document is renamed from `FERRAMENTAS.md` to `TOOLS.md` (same role, project language).

## Language behavior

- **Supported:** `pt-BR` and `en`. Any `pt*` browser language → `pt-BR`; anything else → `en`.
- **Screens:** `react-i18next` with `en.json` and `pt-BR.json`. On first visit the browser language decides; a **PT | EN** switch on the top bar and on the sign-in screen changes it. Before sign-in the choice is kept in `localStorage`; after sign-in it is saved in the account.
- **Account:** `users.locale` (nullable). `GET /api/me` returns it; `PUT /api/me/locale` sets it (`en` or `pt-BR`, otherwise 400). When it is null, the screen saves the detected language once.
- **Alerts:** written in the project owner's saved locale (null → `en`). Texts come from Spring's `MessageSource` (`messages.properties` = English, `messages_pt_BR.properties`).
- **API errors:** the screen sends `Accept-Language`; Spring resolves the ProblemDetail `detail` from the same `MessageSource` (also for Bean Validation messages).

## Approaches

| Option | Trade-off |
|---|---|
| **react-i18next + Spring MessageSource** (chosen) | Industry standard on both sides; adding a language = adding files |
| Own typed dictionary on the screen | No dependency and full type safety, but non-standard and more code to maintain |
| Translate only the screens, alerts always in English | Simpler, but Leony asked for alerts in the user's language |

## Constraints

- Behavior must not change beyond names and languages: every existing test keeps passing (renamed/translated).
- Leony's `backend/.env` is updated to the new variable names, without printing values.
- One commit on `main` at the end, as Leony asked.
