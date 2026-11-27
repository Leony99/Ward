# One status rule for every provider, then Cloudflare

Date: 2026-11-26 · Branch: `feature/more-providers` · Approach chosen by Leony: **1** (the rule first, then Cloudflare,
in the same branch, each part tested and committed on its own).

## Intent

Ward answers one question per product a project uses at a provider: **can the project work normally right now because
of this product?** Leony fixed the answer as three colours, the same for every provider, today and in the future:

| Status | Colour | Meaning |
|---|---|---|
| `UP` | green | everything is fine |
| `WARNING` | yellow | there is a warning, but it still works |
| `DOWN` | red | anything that keeps the project from working normally |

- `SLEEPING` and `PRESENT` are **removed**. A product Ward has no state of its own for is `UP` when it is in the
  inventory, without an incident and without a project problem (as Google already does since the two-layer check).
- **Errors in the monitored application's own code never count** (an exception in a Worker's JavaScript, a failing
  build). This is the "layer 3" Leony left out on 2026-11-25; it stays out for every provider.
- The two layers stay as in [the two-layer check](2026-11-25-two-layer-check-design.md): layer 1 is the provider
  (its public status page), layer 2 is the project inside the provider (read with the read-only key). The same three
  colours apply to both: a problem in either layer that stops the project is red; a warning that does not stop it is
  yellow.

Then Ward gets its second provider, **Cloudflare** (the Pack site runs on Cloudflare Workers), already built on this
rule. Neon comes later (its API has no read-only key; decided to wait).

## Goals / non-goals / anti-goals

- Goals: the three statuses everywhere (backend, history, reports, screens); Google mapped to them; a Cloudflare
  provider with inventory, layer 1, layer 2 and its own "How to get a key" instructions.
- Non-goals: Neon; checks from several regions; detail panels on click (phase 2's "detail" stays as it is today).
- Anti-goals: turning a row red or yellow because of the application's own code; a status page that is down turning
  projects red (it is skipped, as today); accepting a Cloudflare token that can change anything.

## Part 1 — the status rule

### Backend

- `ProductStatus`: `UP`, `WARNING`, `DOWN`. `down()` stays (only `DOWN` is an outage); add `warning()`.
- **History** (`status_event`): an event is recorded on **every change of status** (UP ↔ WARNING ↔ DOWN), not only
  down / not down. Downtime (`downSince`, "was down for") is still only about `DOWN`; a yellow product is not down.
- **Migration V7**: `UPDATE status_event SET status = 'UP' WHERE status IN ('SLEEPING', 'PRESENT')`.
- `StatusRule` keeps its shape and the retry ("the retry's answer wins"), with one more change kind:
  - `WENT_DOWN` / `CAME_BACK` as today (CAME_BACK may come back to UP or to WARNING);
  - **`WARNED`**: UP → WARNING; **`CLEARED`**: WARNING → UP. Both are recorded; no downtime.
  - DOWN → WARNING is `CAME_BACK` (it works again, with a warning).
- **Reports** (`AlertText`): a yellow line `⚠ {product} · {detail}`; in `CHANGES` mode the report goes out for
  `WENT_DOWN`, `CAME_BACK`, `WARNED` and `CLEARED`; titles get "has a warning" / "warning cleared". The `report.line.
  sleeping` / `present` messages go. A report whose only news are warnings is still sent (Leony sees every change).
  *(My call: warnings are news too; if they turn out noisy, a later "warnings only on screen" option is cheap.)*
- **Google, mapped to the rule:**
  - layer 1: `SERVICE_OUTAGE` and `SERVICE_DISRUPTION` → `DOWN` (as today); **`SERVICE_INFORMATION` → `WARNING`**
    (today it is ignored);
  - layer 2: billing off → `DOWN`; Cloud Run service not ready → `DOWN`; **service ready but its newest revision
    failed (traffic still on an older, ready one) → `WARNING`**; Scheduler and Functions as today (their reds stay red).
    *(My call on the Cloud Run case: the site works on the previous version, so it is a warning, not an outage. If the
    newest revision failed because of the application's code, the warning is about the deploy, not the code itself.)*

### Screens

- New colour token `warn` (yellow, e.g. `#ffd166`) with its status diamond; the legend becomes up / warning / down /
  checking.
- Totals and the card badge count `WARNING` on its own: "1 down", else "1 warning", else "all up".
- The provider box: red border when it could not be read (as today); **green** when every product is `UP`; **yellow**
  when there is a `WARNING` and nothing `DOWN`; neutral otherwise (still checking, a product down — the rows say it).
- The "+ 2 more" fold **goes** (decided by Leony): every product is a row with its status. A product Ward only checks
  through layer 1 (e.g. Google's Secret Manager) is a green row while it exists and its provider has no incident —
  "it exists and is not down" counts as up.

## Part 2 — Cloudflare

Key: `cloudflare`, name "Cloudflare". Needs a key: a Cloudflare **API token** (string).

### The token and its validation

- The person creates a **custom API token** restricted to **one account** and only **Read** permissions:
  Account → Workers Scripts Read, Account Analytics Read, Cloudflare Pages Read, Workers R2 Storage Read, D1 Read,
  Workers KV Storage Read, Account API Tokens Read; Zone (the site's zones) → Zone Read, SSL and Certificates Read,
  Workers Routes Read.
- `validate`:
  1. the token is active (`/accounts/{id}/tokens/verify` for account tokens, `/user/tokens/verify` for user tokens);
  2. it reaches exactly one account (`GET /accounts`); more than one → problem "restrict the token to one account";
  3. Ward reads **the token's own policies** (that is what "API Tokens Read" is for) and refuses any permission that is
     not a Read one, naming it — the same promise as Google's "cannot change anything";
  4. a missing permission from the list is named, as Google names a missing role.
  Account shown on screen: "{account name} · {token name}".
- *(Builder: the exact verify/policies endpoints for account-owned vs user tokens must be checked against the API
  during implementation; the behaviour above is what is fixed.)*

### Inventory: the products of the project, not of the account

Ward checks **the products the monitored project uses** (Leony, 2026-11-26), not everything in the account. A
Cloudflare account often holds several sites, and a token cannot be limited to some Workers, only to the whole
account. So:

- When the Cloudflare key is checked in the project's window, Ward lists the account's resources by product —
  **Workers** (scripts), **Pages** (projects), **R2** (buckets), **D1** (databases), **Workers KV** (namespaces) — and
  the person **ticks the ones this project uses** (nothing ticked = cannot save). Editing the project shows the same
  list, with the current choice ticked, so it can change later.
- The choice is stored with the connection (product + resource names), not secret, next to the encrypted key.
- On each run, the inventory is the ticked resources that still exist. A ticked resource that no longer exists in the
  account is **DOWN** ("{name} no longer exists in the account"): the project used it and it is gone.
- Products appear only when at least one of their resources is ticked. Cloudflare is global: products have no region.
- Google is unchanged: there the key already belongs to one Google Cloud project, which is the monitored project.

### Layer 1 — cloudflarestatus.com

`https://www.cloudflarestatus.com/api/v2/summary.json` (Atlassian Statuspage, no token), cached 1 minute like Google's
page; if it fails, layer 1 is skipped on that check.

- Product components only (e.g. "Workers", "Pages", "R2", "D1", "Workers KV", "SSL Certificate Provisioning"); the
  hundreds of data-centre location components are ignored.
- Component `major_outage` or `partial_outage`, or an unresolved incident with impact `major`/`critical` on it →
  **DOWN** (layer 2 skipped, as with Google).
- Component `degraded_performance` or `under_maintenance`, or an unresolved incident with impact `minor`/`none` →
  **WARNING** (layer 2 still runs; a red from layer 2 wins).

### Layer 2 — the project inside Cloudflare

Layer 2 reads **every product the project uses** (whatever the inventory found), each with the checks its API allows:
the state of its resources, and the plan limits that make it stop. The Pack only uses Workers today, but a project with
Pages, R2, D1 or KV gets the same treatment.

Workers:

| Finding | Status |
|---|---|
| no active deployment (the script exists but nothing is published) | DOWN |
| a custom domain or route of the Worker that is not active | DOWN |
| the SSL certificate of the Worker's hostname not active or expired | DOWN |
| free plan: today's requests reached the daily limit (100,000) | DOWN |
| free plan: today's requests ≥ 80 % of the daily limit | WARNING |
| certificate expiring within 14 days (and not renewing) | WARNING |
| otherwise | UP |

- Requests per day come from the GraphQL Analytics API (Account Analytics Read), summed for the account (the limit is
  per account), UTC day. *(Builder: how the free plan is detected without billing permissions is to be confirmed; if it
  cannot be, the usage check assumes the free limit only when the account's Workers subdomain plan says free, else it
  is skipped.)*
- Execution errors of the Worker's code (`scriptThrewException`) **never** change the status (anti-goal).
The other products, same idea (DOWN = it stops; WARNING = close to stopping or something to look at):

| Product | DOWN | WARNING |
|---|---|---|
| Pages | a custom domain not active, or its certificate not active or expired; no production deployment | certificate expiring within 14 days |
| R2 | a bucket the project has is gone or its access is blocked by the account (e.g. R2 not enabled / suspended) | free plan: storage or operations ≥ 80 % of the monthly free limit |
| D1 | a database at its size limit (writes fail) | a database ≥ 80 % of its size limit; free plan: daily reads/writes ≥ 80 % of the limit |
| D1 / KV, free plan | today's reads or writes reached the daily limit (requests fail) | ≥ 80 % of a daily limit |

- A failed Pages build is the application's code: not counted (the previous deployment keeps serving).
- Limits come from the same Analytics API and the product's own API (sizes); where a limit or a state cannot be read
  with the read-only token, that check is skipped and the product is UP for it. *(Builder: confirm each limit's source;
  the free-plan limits are those published by Cloudflare at implementation time.)*
- A product whose API gives Ward nothing of its own to read (no state, no limit) is only checked by layer 1.

### Screens

- Cloudflare becomes choosable in "+ Provider" and in "How to get a key" ("soon" stays only on Neon).
- "How to get a key" for Cloudflare: the dashboard steps (My Profile or Manage Account → API Tokens → Create Token →
  Custom token → the permissions above → Account resources: only this account → Zone resources: the site's zones →
  create, copy). **No CLI section**: wrangler cannot create API tokens, so the CLI column is hidden for providers
  without one (`KeyCli` returns nothing and its heading goes too).

## Documentation

README "How a provider is checked" rewritten with the three colours and a Cloudflare column; backend and frontend
READMEs; package and folder diagrams; a status-colour table in the frontend README's Look section.

## Implementation notes (resolved, 2026-11-26)

- Verify / token details: account-owned tokens at `/accounts/{id}/tokens/verify` and `/accounts/{id}/tokens/{token}`,
  user tokens at `/user/tokens/…`; the details need "API Tokens Read", added to the permissions.
- The ticked resources are stored as text lines `product:name` (`project_provider.resources`, migration V8), like the
  products' resources, not JSON.
- The free plan cannot be read without billing access: it is assumed unless `/accounts/{id}/subscriptions` (readable
  only with billing access) shows a paid Workers plan.
- Read now: Workers (deployment, custom domains and routes on active zones, certificates, daily requests), Pages
  (production deployment, domains), D1 (database size). Not read yet: KV and D1 daily read/write limits, R2 limits,
  Pages certificates' expiry.
- The API shapes are the ones the fake server in `CloudflareProviderTest` mirrors; the first real token confirms them.

## Left to the builder

Endpoint details and JSON shapes of the Cloudflare API and status page; message wording (English and Portuguese);
the exact yellow hex (contrast-checked against `night`); test layout (a fake Cloudflare server like Google's).
