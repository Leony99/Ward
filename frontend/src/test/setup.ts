// Before each test file: jest-dom's matchers (toBeInTheDocument, toHaveAttribute...) and the screen texts.
// Cleaning the screen between tests is automatic (globals: true in vite.config.ts).
import '@testing-library/jest-dom/vitest'
import { beforeEach } from 'vitest'
import i18n from '../i18n'

// Every test starts in English with nothing saved in the browser; a test that wants Portuguese switches itself
beforeEach(async () => {
  localStorage.clear()
  await i18n.changeLanguage('en')
})
