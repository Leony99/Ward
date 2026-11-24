import { describe, expect, it } from 'vitest'
import { reorder } from './reorder'

// The new order of the cards after dropping one on another's place.
describe('reorder', () => {
  it('moves a card forward', () => {
    expect(reorder(['a', 'b', 'c', 'd'], 'a', 'c')).toEqual(['b', 'c', 'a', 'd'])
  })

  it('moves a card back', () => {
    expect(reorder(['a', 'b', 'c', 'd'], 'd', 'b')).toEqual(['a', 'd', 'b', 'c'])
  })

  it('dropping on itself or outside changes nothing', () => {
    expect(reorder(['a', 'b'], 'a', 'a')).toBeNull()
    expect(reorder(['a', 'b'], 'a', null)).toBeNull()
    expect(reorder(['a', 'b'], 'x', 'a')).toBeNull()
  })
})
