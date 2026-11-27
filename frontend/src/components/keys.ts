// The providers that have key instructions (KeyInstructions): Google Cloud and Cloudflare.
export function hasKeyInstructions(provider: string) {
  return provider === 'google-cloud' || provider === 'cloudflare'
}

// Whether the provider's key can be made with its CLI (Google: gcloud). Cloudflare's wrangler cannot create API tokens.
export function hasCli(provider: string) {
  return provider === 'google-cloud'
}

// The heading of a provider's steps: its console (Google) or its dashboard (Cloudflare)
export function stepsTitle(provider: string) {
  return provider === 'cloudflare' ? 'keys.dashboard' : 'keys.console'
}
