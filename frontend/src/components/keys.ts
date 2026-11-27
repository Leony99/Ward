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
