import { describe, expect, it } from 'vitest'
import { CLOUDFLARE_PERMISSIONS } from './keys'

// The backend's catalog, loaded only when the test runs (import.meta.glob): the type check (tsc -b, also run inside the
// Docker image, which holds only frontend/) never has to find the file.
const files = import.meta.glob<{ required: string[]; products: { permission?: string }[] }>(
  '../../../backend/src/main/resources/catalog/cloudflare.json',
  { eager: true, import: 'default' },
)

// The permissions the Cloudflare steps list are exactly the ones the backend's catalog uses (and allows)
describe('CLOUDFLARE_PERMISSIONS', () => {
  it('matches the permissions of the backend catalog, each once', () => {
    const catalog = Object.values(files)[0]
    expect(catalog).toBeDefined()
    const inCatalog = new Set([...catalog.required, ...catalog.products.flatMap((p) => (p.permission ? [p.permission] : []))])
    const listed = [...CLOUDFLARE_PERMISSIONS.zone, ...CLOUDFLARE_PERMISSIONS.account].map(([name]) => name)

    expect(new Set(listed).size).toBe(listed.length)
    expect([...listed].sort()).toEqual([...inCatalog].sort())
  })
})
