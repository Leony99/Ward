import { useEffect } from 'react'
import { useMe, useSaveLanguage } from '../api/queries'
import { adoptLanguage, currentLanguage } from '.'
import { clearPendingChoice, hasPendingChoice, isLanguage } from './language'

// After sign-in, puts the screen and the account on the same language:
//
//   - a choice made before sign-in (or while the save failed) → saved to the account;
//   - the account has no language yet → saves the one the screen is using (the browser's);
//   - otherwise the account wins (e.g. chosen on another device) → the screen switches to it.
export function useAccountLanguage() {
  const me = useMe()
  // mutate is stable across renders (TanStack Query), so it does not make the effect run again
  const { mutate: save } = useSaveLanguage()
  const saved = me.data?.locale
  const signedIn = me.data !== undefined

  useEffect(() => {
    if (!signedIn) return
    const screen = currentLanguage()
    if (hasPendingChoice() || saved === null) {
      if (saved === screen) clearPendingChoice()
      else save(screen, { onSuccess: clearPendingChoice })
      return
    }
    if (isLanguage(saved) && saved !== screen) adoptLanguage(saved)
  }, [signedIn, saved, save])
}
