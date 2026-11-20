// The languages the screens speak and where the choice is kept. No React and no i18next here: only rules.
//
//   - First visit: the browser's language decides. Any Portuguese ("pt", "pt-PT", "pt-BR") → pt-BR; anything else → en.
//   - Choosing on the PT | EN switch is kept in localStorage, so it survives the trip to GitHub or Google and back.
//   - "pending" marks a choice not yet saved to the account: after sign-in, the dashboard saves it (PUT /api/me/locale).

export type Language = 'en' | 'pt-BR'

export const LANGUAGES: readonly Language[] = ['en', 'pt-BR']

const STORAGE_KEY = 'ward.language'
const PENDING_KEY = 'ward.language.pending'

export function isLanguage(value: unknown): value is Language {
  return value === 'en' || value === 'pt-BR'
}

// The browser's preferred language (the first of the list) becomes one of Ward's
export function detect(browserLanguage: string | undefined): Language {
  return browserLanguage?.toLowerCase().startsWith('pt') ? 'pt-BR' : 'en'
}

// localStorage can be blocked (private mode, strict settings): then the choice only lasts while the page is open
function read(key: string): string | null {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

function write(key: string, value: string | null) {
  try {
    if (value === null) localStorage.removeItem(key)
    else localStorage.setItem(key, value)
  } catch {
    // nothing to do: see read()
  }
}

// The language the screen starts in: the last one used in this browser or, the first time, the browser's
export function initialLanguage(): Language {
  const saved = read(STORAGE_KEY)
  if (isLanguage(saved)) return saved
  return detect(navigator.languages?.[0] ?? navigator.language)
}

export function remember(language: Language, pending: boolean) {
  write(STORAGE_KEY, language)
  if (pending) write(PENDING_KEY, '1')
}

export function hasPendingChoice(): boolean {
  return read(PENDING_KEY) === '1'
}

export function clearPendingChoice() {
  write(PENDING_KEY, null)
}
