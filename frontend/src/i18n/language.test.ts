import { describe, expect, it, vi } from 'vitest'
import { clearPendingChoice, detect, hasPendingChoice, initialLanguage, remember } from './language'

// Which language the screen starts in, and where a choice is kept until it reaches the account.
describe('detect', () => {
  it.each<[string | undefined, string]>([
    ['pt-BR', 'pt-BR'],
    ['pt', 'pt-BR'],
    ['pt-PT', 'pt-BR'],
    ['PT-br', 'pt-BR'],
    ['en-US', 'en'],
    ['es', 'en'],
    ['fr-FR', 'en'],
    [undefined, 'en'],
  ])('browser %s → %s', (browser, expected) => {
    expect(detect(browser)).toBe(expected)
  })
})

describe('initialLanguage', () => {
  it('first visit follows the browser', () => {
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['pt-BR', 'en'])

    expect(initialLanguage()).toBe('pt-BR')

    vi.restoreAllMocks()
  })

  it('a language used before wins over the browser', () => {
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['pt-BR'])
    remember('en', false)

    expect(initialLanguage()).toBe('en')

    vi.restoreAllMocks()
  })

  it('ignores a broken saved value', () => {
    vi.spyOn(navigator, 'languages', 'get').mockReturnValue(['en-US'])
    localStorage.setItem('ward.language', 'klingon')

    expect(initialLanguage()).toBe('en')

    vi.restoreAllMocks()
  })
})

describe('pending choice', () => {
  it('a choice stays pending until it is saved to the account', () => {
    remember('pt-BR', true)
    expect(hasPendingChoice()).toBe(true)

    clearPendingChoice()

    expect(hasPendingChoice()).toBe(false)
  })

  it('following the account is not a pending choice', () => {
    remember('pt-BR', false)

    expect(hasPendingChoice()).toBe(false)
  })
})
