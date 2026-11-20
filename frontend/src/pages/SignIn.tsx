import { motion } from 'motion/react'
import { useTranslation } from 'react-i18next'
import { Brand } from '../components/Brand'
import { LanguageSwitch } from '../components/LanguageSwitch'

// Sign-in screen: GitHub and Google only. The buttons are plain links to Spring, which handles the round trip with
// the provider and sends the browser back to "/" already signed in. If it fails, it comes back here with ?error=:
//   unauthorized → the account is not on the allow list (or the e-mail is not verified)
//   login-failed → the person cancelled at the provider, or it did not answer
// The PT | EN choice made here is kept in the browser and saved to the account right after sign-in.
const ERRORS = ['unauthorized', 'login-failed'] as const

export function SignIn({ error }: { error: string | undefined }) {
  const { t } = useTranslation()
  const known = ERRORS.find((e) => e === error)

  return (
    <main className="relative z-10 grid min-h-screen place-items-center px-4 py-10">
      <motion.section
        className="glass w-full max-w-[420px] px-7 pt-9 pb-7"
        initial={{ opacity: 0, y: 18, filter: 'blur(6px)' }}
        animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
        transition={{ duration: 0.7, ease: [0.16, 1, 0.3, 1] }}
      >
        <div className="flex items-center justify-between gap-4">
          <Brand />
          <LanguageSwitch />
        </div>

        <h1 className="mt-8 text-[clamp(30px,6vw,40px)] leading-[1.02]">
          {t('signIn.titleLine1')}
          <br />
          <em className="gradient-text not-italic">{t('signIn.titleLine2')}</em>
        </h1>
        <p className="mt-3 text-soft">{t('signIn.lead')}</p>

        {known && (
          <p role="alert" className="mt-5 border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
            {t(`signIn.error.${known}`)}
          </p>
        )}

        <div className="mt-7 grid gap-3">
          <a className="btn btn-solid w-full" href="/oauth2/authorization/github">
            <GithubIcon />
            {t('signIn.github')}
          </a>
          <a className="btn w-full" href="/oauth2/authorization/google">
            <GoogleIcon />
            {t('signIn.google')}
          </a>
        </div>

        <p className="mt-6 text-xs text-muted">{t('signIn.restricted')}</p>
      </motion.section>
    </main>
  )
}

function GithubIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M12 .5a11.5 11.5 0 0 0-3.64 22.41c.58.1.79-.25.79-.56v-2c-3.2.7-3.88-1.37-3.88-1.37-.52-1.33-1.28-1.69-1.28-1.69-1.05-.71.08-.7.08-.7 1.16.08 1.77 1.19 1.77 1.19 1.03 1.77 2.7 1.26 3.36.96.1-.75.4-1.26.73-1.55-2.55-.29-5.24-1.28-5.24-5.69 0-1.26.45-2.28 1.19-3.09-.12-.29-.52-1.46.11-3.05 0 0 .97-.31 3.17 1.18a11 11 0 0 1 5.77 0c2.2-1.49 3.17-1.18 3.17-1.18.63 1.59.23 2.76.11 3.05.74.81 1.19 1.83 1.19 3.09 0 4.42-2.7 5.4-5.26 5.68.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.8.56A11.5 11.5 0 0 0 12 .5Z" />
    </svg>
  )
}

function GoogleIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true">
      <path fill="#EA4335" d="M12 10.2v3.9h5.4c-.24 1.25-.96 2.3-2.04 3.02l3.3 2.56C20.6 17.9 21.7 15.2 21.7 12c0-.62-.06-1.22-.16-1.8H12Z" />
      <path fill="#34A853" d="M6.6 14.3l-.74.57-2.63 2.05C4.88 20.2 8.2 22.3 12 22.3c2.75 0 5.06-.9 6.66-2.46l-3.3-2.56c-.9.6-2.06.97-3.36.97-2.6 0-4.8-1.75-5.58-4.1l.18.15Z" />
      <path fill="#4A90E2" d="M3.23 7.08A10.2 10.2 0 0 0 2.1 12c0 1.77.42 3.44 1.13 4.92l3.37-2.62A6.1 6.1 0 0 1 6.27 12c0-.8.14-1.57.37-2.3L3.23 7.08Z" />
      <path fill="#FBBC05" d="M12 5.94c1.48 0 2.8.5 3.84 1.5l2.88-2.88C16.96 2.92 14.7 2 12 2 8.2 2 4.88 4.1 3.23 7.08l3.4 2.62C7.2 7.7 9.4 5.94 12 5.94Z" />
    </svg>
  )
}
