import { useTranslation } from 'react-i18next'
import { chooseLanguage } from '../i18n'
import { type Language, LANGUAGES } from '../i18n/language'

// The PT | EN switch. It changes the screen right away and remembers the choice in the browser;
// onChoose lets the dashboard also save it in the account. vertical stacks PT over EN (the collapsed side menu).
const SHORT: Record<Language, string> = { en: 'EN', 'pt-BR': 'PT' }

export function LanguageSwitch({ onChoose, vertical = false }: { onChoose?: (language: Language) => void; vertical?: boolean }) {
  const { t, i18n } = useTranslation()
  // read through useTranslation's i18n so the switch re-renders when the language changes
  const active: Language = i18n.language === 'pt-BR' ? 'pt-BR' : 'en'

  function choose(language: Language) {
    if (language === active) return
    chooseLanguage(language)
    onChoose?.(language)
  }

  return (
    <div role="group" aria-label={t('language.label')} className={`inline-flex items-center text-[12px] font-semibold tracking-[0.12em] ${vertical ? 'flex-col gap-1' : ''}`}>
      {[...LANGUAGES].reverse().map((language, i) => (
        <span key={language} className="inline-flex items-center">
          {i > 0 && !vertical && (
            <span aria-hidden="true" className="px-1.5 text-line">
              |
            </span>
          )}
          <button
            type="button"
            lang={language}
            aria-label={t(`language.${language}`)}
            aria-pressed={language === active}
            onClick={() => choose(language)}
            className={language === active ? 'text-cyan' : 'text-muted hover:text-ink'}
          >
            {SHORT[language]}
          </button>
        </span>
      ))}
    </div>
  )
}
