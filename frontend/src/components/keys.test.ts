import { describe, expect, it } from 'vitest'
import catalog from '../../../backend/src/main/resources/catalog/cloudflare.json'
import { CLOUDFLARE_PERMISSIONS } from './keys'

// The permissions the Cloudflare steps list are exactly the ones the backend's catalog uses (and allows)
describe('CLOUDFLARE_PERMISSIONS', () => {
  it('matches the permissions of the backend catalog, each once', () => {
    const products = catalog.products as { permission?: string }[]
    const inCatalog = new Set([...catalog.required, ...products.flatMap((p) => (p.permission ? [p.permission] : []))])
    const listed = [...CLOUDFLARE_PERMISSIONS.zone, ...CLOUDFLARE_PERMISSIONS.account].map(([name]) => name)

    expect(new Set(listed).size).toBe(listed.length)
    expect([...listed].sort()).toEqual([...inCatalog].sort())
  })
})
