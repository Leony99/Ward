// The shapes Ward's API returns and receives (they mirror the backend DTOs).

// A product's status, the same rule for every provider: UP (green, all fine), WARNING (yellow, a warning but it still
// works), DOWN (red, something keeps the project from working normally). CHECKING: no status yet since Ward started.
export type ProductStatus = 'UP' | 'WARNING' | 'DOWN' | 'CHECKING'

// A short explanation to translate: a key of the screen's JSON (the same keys as the backend) and its arguments
export interface Detail {
  code: string
  args: string[]
}

// A row of a box: a product found in the provider ("Google Cloud Run"), with the names of its resources
export interface Product {
  id: string
  product: string
  name: string
  resources: string[]
  status: ProductStatus
  detail: Detail | null
  checkedAt: string | null
  // the app does not depend on it (what the provider creates by itself): watched, but never DOWN
  background: boolean
}

// A box: a provider connected to the project. inspectedAt: its last successful read (null = not yet);
// unreachable: it could not be read on its last run (error says why).
export interface Provider {
  id: string
  provider: string
  name: string
  // whose key it uses ("pack-prod · ward-reader@…"); null for providers without a key. The key never comes back.
  account: string | null
  unreachable: boolean
  error: Detail | null
  inspectedAt: string | null
  products: Product[]
  // the resources ticked for this project, by product key (providers whose key reaches more, like Cloudflare); null
  // for the others
  resources: Record<string, string[]> | null
}

// How Ward connects to a provider: only its status page, a key that can only read (Google Cloud, Cloudflare), or a
// direct connection with a user that can only read (Neon's database)
export type ConnectionForm = 'STATUS_PAGE' | 'READ_ONLY_KEY' | 'DIRECT'

// What Ward watches at a provider (the Providers page): the status page of layer 1, checks that apply to every
// product, and each product with its status-page component (layer 1) and its own checks (layer 2). A check's code is a
// message key under "catalog."; status UP is "exists = up".
export interface CatalogCheck {
  status: 'UP' | 'WARNING' | 'DOWN'
  code: string
}
// states: layer 2 by the state of each resource (Google: from the inventory). A list of values = the product has a
// state; an empty list = it has none (up while it exists); null = the provider does not split its products this way.
export interface CatalogState {
  value: string
  status: 'UP' | 'WARNING' | 'DOWN'
}
export interface CatalogProduct {
  name: string
  statusComponent: string
  checks: CatalogCheck[]
  states?: CatalogState[] | null
}
export interface Catalog {
  statusPage: string | null
  everyProduct: CatalogCheck[]
  products: CatalogProduct[]
}

// GET /api/providers: a provider a project can be connected to. needsCredentials: connecting asks for a key or a
// connection string. choosesResources: the key reaches more than the project (a Cloudflare account), so its resources
// are ticked.
export interface ProviderInfo {
  key: string
  name: string
  connectionForm: ConnectionForm
  needsCredentials: boolean
  choosesResources: boolean
  catalog: Catalog
}

// POST /api/providers/{key}/validate: whose key it is, or why it is refused (empty problems = accepted)
// resources: what the key reaches, by product key, to tick (providers that choose resources; empty otherwise)
export interface KeyCheck {
  account: string | null
  problems: Detail[]
  resources: Record<string, string[]>
}

// A provider in a project request: its key, the provider's key (credentials) only when new or replaced, and the
// ticked resources for providers that choose them (null for the others)
export interface ProviderRequest {
  provider: string
  credentials: string | null
  resources: Record<string, string[]> | null
}

// When the project is checked: every intervalMinutes (15, 30, 60, 120, 360, 720), aligned to the clock, or at
// fixed dailyTimes ("06:00", 1 to 6, in 5-minute steps). timeZone: IANA name, taken from the browser on save.
export type ScheduleType = 'INTERVAL' | 'DAILY'

export interface Schedule {
  type: ScheduleType
  intervalMinutes: number | null
  dailyTimes: string[]
  timeZone: string
}

// When the report goes out: only when a product goes down or comes back, or after every scheduled check
export type ReportMode = 'CHANGES' | 'ALWAYS'

// lastCheckAt: the project's last run since Ward started; nextCheckAt: its next slot (null = nothing to check)
export interface Project {
  id: string
  name: string
  description: string | null
  providers: Provider[]
  schedule: Schedule
  reportMode: ReportMode
  lastCheckAt: string | null
  nextCheckAt: string | null
}

// GET /api/projects
export interface Dashboard {
  projects: Project[]
}

// POST and PUT /api/projects. providers: the keys of the connected providers, in the order of the boxes.
export interface ProjectRequest {
  name: string
  description: string | null
  providers: ProviderRequest[]
  schedule: Schedule
}

export type ChannelType = 'EMAIL' | 'DISCORD' | 'WHATSAPP'

// GET /api/projects/{id}/channels
export interface Channel {
  type: ChannelType
  active: boolean
  maskedTarget: string | null
  available: boolean
}

// PUT /api/projects/{id}/channels. Null target = keep what is already saved.
export interface ChannelRequest {
  type: ChannelType
  active: boolean
  target: string | null
}

// GET /api/me. locale: the language saved in the account ("en" or "pt-BR"); null = not chosen yet.
export interface Me {
  id: string
  email: string
  name: string | null
  avatarUrl: string | null
  locale: string | null
}
