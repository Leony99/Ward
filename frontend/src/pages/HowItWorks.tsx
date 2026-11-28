import { motion } from 'motion/react'
import { Link } from '@tanstack/react-router'
import { Fragment, useId } from 'react'
import { useTranslation } from 'react-i18next'
import { LayerCard } from '../components/LayerCard'

// "How Ward works", in three parts: how to use it (five steps, from the key to reading the card); how a provider is
// checked (the key's inventory first — it says which products, and so which incidents, matter — then layer 1, layer
// 2, up; the two layers are the same cards as on Providers, layer 2 with its two kinds of product); and when a check runs and what follows (the timer, everything at once, the second try, only the
// changes recorded, when a report goes out). The same as the README's "How Ward works". How to get each key is its
// own page (GetAKey); every product, check by check, is on Providers.

const USE = ['key', 'project', 'provider', 'notifications', 'card'] as const

// The steps of a check, in order: the inventory, the two layers (LayerCard, the same as on Providers), up
const STEPS = ['inventory', 'layer1', 'layer2', 'up'] as const

const RUN = ['schedule', 'together', 'retry', 'record', 'report'] as const

const link = 'text-cyan underline underline-offset-2'

export function HowItWorks() {
  const { t } = useTranslation()
  return (
    <main className="mx-auto max-w-[1100px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
      <p className="eyebrow">
        <span>{t('how.eyebrow')}</span>
      </p>
      <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('how.title')}</h1>
      <p className="mt-4 max-w-[68ch] text-soft">{t('how.intro')}</p>

      <UseSection />
      <CheckSection />
      <RunSection />
    </main>
  )
}

function Section({ title, intro, children }: { title: string; intro?: React.ReactNode; children: React.ReactNode }) {
  const titleId = useId()
  return (
    <section aria-labelledby={titleId} className="mt-14">
      <h2 id={titleId} className="text-2xl">
        {title}
      </h2>
      {intro && <p className="mt-3 max-w-[68ch] text-sm text-soft">{intro}</p>}
      {children}
    </section>
  )
}

function UseSection() {
  const { t } = useTranslation()
  return (
    <Section title={t('how.use.title')} intro={t('how.use.intro')}>
      <ol aria-label={t('how.use.steps')} className="mt-6 grid gap-2 md:grid-cols-2 lg:grid-cols-3">
        {USE.map((step, i) => (
          <motion.li
            key={step}
            initial={{ opacity: 0, y: 12 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.45, delay: i * 0.06, ease: [0.16, 1, 0.3, 1] }}
            className="grid content-start gap-2 border border-line bg-glass p-4"
          >
            <p className="font-mono text-xs text-cyan">{String(i + 1).padStart(2, '0')}</p>
            <h3 className="font-body text-[15px] font-bold tracking-normal">{t(`how.use.${step}.title`)}</h3>
            <p className="text-sm text-soft">
              {t(`how.use.${step}.text`)}
              {step === 'key' && (
                <>
                  {' '}
                  <Link to="/how-to-get-a-key" className={link}>
                    {t('menu.getKey')}
                  </Link>
                  .
                </>
              )}
            </p>
          </motion.li>
        ))}
      </ol>
    </Section>
  )
}

function CheckSection() {
  const { t } = useTranslation()
  return (
    <Section title={t('how.check.title')} intro={t('how.check.intro')}>
      <ol aria-label={t('how.check.steps')} className="mt-6 grid gap-2 md:grid-cols-[1fr_auto_1fr_auto_1fr_auto_1fr] md:items-stretch">
        {STEPS.map((step, i) => (
          <Fragment key={step}>
            {i > 0 && (
              <li aria-hidden="true" className="grid place-items-center text-cyan">
                <span className="md:hidden">↓</span>
                <span className="hidden md:inline">→</span>
              </li>
            )}
            <motion.li
              initial={{ opacity: 0, y: 12 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.45, delay: i * 0.08, ease: [0.16, 1, 0.3, 1] }}
              className={`grid content-start gap-2 border p-4 ${step === 'up' ? 'border-up/35' : 'border-line bg-glass'}`}
            >
              {step === 'layer1' || step === 'layer2' ? (
                <LayerCard layer={step} />
              ) : (
                <>
                  <p className="text-[11px] tracking-[0.14em] text-muted uppercase">{t(`how.check.${step}.source`)}</p>
                  <h3 className={`font-body text-[15px] font-bold tracking-normal ${step === 'up' ? 'text-up' : ''}`}>
                    {t(`how.check.${step}.title`)}
                  </h3>
                  <p className="text-sm text-soft">{t(`how.check.${step}.what`)}</p>
                </>
              )}
            </motion.li>
          </Fragment>
        ))}
      </ol>

      <ul className="mt-6 grid max-w-[80ch] list-disc gap-2 pl-5 text-sm text-soft marker:text-cyan">
        <li>{t('how.check.order')}</li>
        <li>{t('how.check.statusPageDown')}</li>
        <li>{t('how.check.background')}</li>
        <li>{t('how.check.notChecked')}</li>
      </ul>
    </Section>
  )
}

function RunSection() {
  const { t } = useTranslation()
  return (
    <Section title={t('how.run.title')}>
      <ul className="mt-4 grid max-w-[80ch] list-disc gap-2 pl-5 text-sm text-soft marker:text-cyan">
        {RUN.map((item) => (
          <li key={item}>{t(`how.run.items.${item}`)}</li>
        ))}
      </ul>
    </Section>
  )
}
