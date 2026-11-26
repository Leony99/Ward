// The providers that have key instructions (KeyInstructions). Today only Google Cloud.
export function hasKeyInstructions(provider: string) {
  return provider === 'google-cloud'
}
