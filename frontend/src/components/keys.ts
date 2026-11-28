import type { ConnectionForm } from '../api/types'

// The providers that have key instructions (KeyInstructions): Google Cloud, Cloudflare and Neon.
export function hasKeyInstructions(provider: string) {
  return provider === 'google-cloud' || provider === 'cloudflare' || provider === 'neon'
}

// The words of the key guide: a key (Google Cloud, Cloudflare) or a connection string (Neon, a direct connection)
export function guideWords(form: ConnectionForm | undefined) {
  return form === 'DIRECT' ? 'guide.direct' : 'guide.key'
}

// Whether the provider's key can be made with its CLI (Google: gcloud). Cloudflare's wrangler cannot create API tokens.
export function hasCli(provider: string) {
  return provider === 'google-cloud'
}

// The heading of a provider's steps: its console (Google) or its dashboard (Cloudflare)
export function stepsTitle(provider: string) {
  return provider === 'cloudflare' ? 'keys.dashboard' : 'keys.console'
}

// Cloudflare's Read permissions Ward uses, by the kind Cloudflare files them under when creating a token (Zone,
// Account), each with the products it shows. The same list as the backend's catalog (catalog/cloudflare.json, each
// product's "permission"; keys.test.ts checks it). Zone Read is the only required one.
export const CLOUDFLARE_PERMISSIONS = {
  zone: [
    ['Zone Read', 'Zones, Spectrum, Snippets, API Shield'],
    ['SSL and Certificates Read', 'SSL/TLS, SSL for SaaS, Keyless SSL, Geo Key Manager'],
    ['Load Balancers Read', 'Load Balancing'],
    ['Health Checks Read', 'Health Checks'],
    ['Waiting Rooms Read', 'Waiting Room'],
    ['Email Routing Rules Read', 'Email Routing'],
  ],
  account: [
    ['Workers Scripts Read', 'Workers, Durable Objects, Workers VPC'],
    ['Pages Read', 'Pages'],
    ['Workers R2 Storage Read', 'R2'],
    ['Workers R2 Data Catalog Read', 'R2 Data Catalog'],
    ['D1 Read', 'D1'],
    ['Workers KV Storage Read', 'Workers KV'],
    ['Queues Read', 'Queues'],
    ['Hyperdrive Read', 'Hyperdrive'],
    ['Vectorize Read', 'Vectorize'],
    ['Workflows Read', 'Workflows'],
    ['Pipelines Read', 'Pipelines'],
    ['Containers Read', 'Containers'],
    ['Workers AI Read', 'Workers AI'],
    ['AI Gateway Read', 'AI Gateway'],
    ['AutoRAG Read', 'AI Search'],
    ['Browser Rendering Read', 'Browser Run'],
    ['Artifacts Read', 'Artifacts'],
    ['Cloudflare Images Read', 'Images'],
    ['Stream Read', 'Stream'],
    ['Calls Read', 'Realtime SFU, Realtime TURN'],
    ['Turnstile Sites Read', 'Turnstile'],
    ['Account Analytics Read', 'Web Analytics'],
    ['Logs Read', 'Logs (Logpush)'],
    ['Notifications Read', 'Notifications'],
    ['Account Filter Lists Read', 'Lists'],
    ['Registrar Domains Read', 'Registrar'],
    ['Email Sending Read', 'Email Sending'],
    ['Account: Secondary DNS Read', 'Secondary DNS'],
    ['DNS Firewall Read', 'DNS Firewall'],
    ['Cloudflare Tunnel Read', 'Tunnel'],
    ['Access: Apps and Policies Read', 'Access, MCP Portal'],
    ['Zero Trust Read', 'Gateway, WARP, CASB, Data Loss Prevention, Digital Experience Monitoring, Email Security, Mesh'],
    ['Magic Transit Read', 'Magic Transit, Network Interconnect'],
    ['Magic WAN Read', 'Cloudflare WAN'],
    ['IP Prefixes Read', 'Bring Your Own IP'],
  ],
} as const satisfies Record<'zone' | 'account', readonly (readonly [string, string])[]>
