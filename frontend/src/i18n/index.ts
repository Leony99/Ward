import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import en from './en.json'
import ptBR from './pt-BR.json'
import { initialLanguage, type Language, remember } from './language'

// i18next: the screen texts in English (en.json) and Brazilian Portuguese (pt-BR.json).
// Components read them with useTranslation(): t('dashboard.title') → "Your projects" / "Seus projetos".
// Adding a language = a new JSON file here and in the backend's messages_<language>.properties.

void i18n.use(initReactI18next).init({
  resources: { en: { translation: en }, 'pt-BR': { translation: ptBR } },
  lng: initialLanguage(),
  fallbackLng: 'en',
  supportedLngs: ['en', 'pt-BR'],
  // React already escapes what it renders
  interpolation: { escapeValue: false },
  // the texts are already here: start synchronously, so the first render is already translated
  initAsync: false,
})

// <html lang> follows the language (screen readers and the browser's spell check use it)
document.documentElement.lang = i18n.language
i18n.on('languageChanged', (language) => {
  document.documentElement.lang = language
})

export function currentLanguage(): Language {
  return i18n.language === 'pt-BR' ? 'pt-BR' : 'en'
}

// The person chose on the PT | EN switch: changes now and is saved to the account at the next chance
export function chooseLanguage(language: Language) {
  remember(language, true)
  void i18n.changeLanguage(language)
}

// The account already has a language (chosen on another device): this browser follows it
export function adoptLanguage(language: Language) {
  remember(language, false)
  void i18n.changeLanguage(language)
}

export default i18n
