import type { Catalog, ConnectionForm, Product, ProductStatus, Project, Provider, ProviderInfo, Schedule } from '../api/types'

// Sample data for the screen tests.

export const NO_CATALOG: Catalog = { statusPage: null, everyProduct: [], products: [] }

// A provider Ward offers (GET /api/providers)
export function info(key: string, name: string, connectionForm: ConnectionForm, choosesResources = false, catalog = NO_CATALOG): ProviderInfo {
  return { key, name, connectionForm, needsCredentials: connectionForm !== 'STATUS_PAGE', choosesResources, catalog }
}

// Every 60 min, São Paulo time (the default of a new project)
export const HOURLY: Schedule = { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: 'America/Sao_Paulo' }

// A row of a box: a product with its status (checked a few seconds before the tests' "now")
export function product(name: string, status: ProductStatus, extra: Partial<Product> = {}): Product {
  return {
    id: crypto.randomUUID(),
    product: name.toLowerCase().replace(/\s/g, '-'),
    name,
    resources: [],
    status,
    detail: status === 'DOWN' ? { code: 'detail.http-status', args: ['503'] } : null,
    checkedAt: status === 'CHECKING' ? null : '2026-11-19T12:59:48Z',
    background: false,
    ...extra,
  }
}

// A box: a provider connected to the project, already read once
export function provider(name: string, products: Product[], extra: Partial<Provider> = {}): Provider {
  return {
    id: crypto.randomUUID(),
    provider: name.toLowerCase().replace(/\s/g, '-'),
    name,
    account: null,
    unreachable: false,
    error: null,
    inspectedAt: '2026-11-19T12:59:48Z',
    products,
    resources: null,
    ...extra,
  }
}

export function project(
  name: string,
  providers: Provider[],
  description: string | null = null,
  extra: Partial<Project> = {},
): Project {
  return {
    id: crypto.randomUUID(),
    name,
    description,
    providers,
    schedule: HOURLY,
    reportMode: 'CHANGES',
    lastCheckAt: null,
    nextCheckAt: null,
    ...extra,
  }
}

// Pack as in the approved sketch: Cloudflare (Workers up), Google Cloud (Cloud Run down, 2 Scheduler jobs, Secret
// Manager up) and Neon (with a warning from its provider)
export function pack(): Project {
  return project(
    'Pack',
    [
      provider('Cloudflare', [product('Cloudflare Workers', 'UP', { resources: ['pack-loja'] })]),
      provider('Google Cloud', [
        product('Google Cloud Run', 'DOWN', { resources: ['pack-api'] }),
        product('Cloud Scheduler', 'UP', { resources: ['keep-alive', 'cleanup'] }),
        product('Secret Manager', 'UP'),
      ]),
      provider('Neon', [
        product('Neon Postgres', 'WARNING', { detail: { code: 'detail.provider-notice', args: ['slow queries'] } }),
      ]),
    ],
    'Clothing store',
  )
}
