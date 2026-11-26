import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import i18n from '../i18n'
import { hasPendingChoice } from '../i18n/language'
import { SignIn } from './SignIn'

// The sign-in screen: GitHub and Google only, no e-mail and password; the PT | EN switch.
describe('SignIn', () => {
  it('shows both buttons pointing to the Spring sign-in', () => {
    render(<SignIn error={undefined} />)

    expect(screen.getByRole('link', { name: /sign in with github/i })).toHaveAttribute(
      'href',
      '/oauth2/authorization/github',
    )
    expect(screen.getByRole('link', { name: /sign in with google/i })).toHaveAttribute(
      'href',
      '/oauth2/authorization/google',
    )
  })

  it('has no e-mail or password field', () => {
    const { container } = render(<SignIn error={undefined} />)

    expect(container.querySelector('input')).toBeNull()
  })

  it("shows Ward's title", () => {
    render(<SignIn error={undefined} />)

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(/your architecture/i)
    expect(screen.getByText('Sign in to see the status of every provider and product of your projects.')).toBeInTheDocument()
  })

  it('warns when the account has no access', () => {
    render(<SignIn error="unauthorized" />)

    expect(screen.getByRole('alert')).toHaveTextContent('This account does not have access to Ward.')
  })

  it('a failed sign-in (e.g. cancelled on GitHub) does not say the account has no access', () => {
    render(<SignIn error="login-failed" />)

    expect(screen.getByRole('alert')).toHaveTextContent('Could not sign in. Try again.')
    expect(screen.getByRole('alert')).not.toHaveTextContent('does not have access')
  })

  it('without an error shows no warning', () => {
    render(<SignIn error={undefined} />)

    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('an unknown error code shows no warning', () => {
    render(<SignIn error="something-else" />)

    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    render(<SignIn error="unauthorized" />)

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(/sua arquitetura/i)
    expect(screen.getByRole('link', { name: /entrar com github/i })).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent('Esta conta não tem acesso ao Ward.')
  })

  it('the PT | EN switch changes the screen and keeps the choice for after sign-in', async () => {
    const user = userEvent.setup()
    render(<SignIn error={undefined} />)
    expect(screen.getByRole('button', { name: 'English' })).toHaveAttribute('aria-pressed', 'true')

    await user.click(screen.getByRole('button', { name: 'Português' }))

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(/sua arquitetura/i)
    expect(screen.getByRole('button', { name: 'Português' })).toHaveAttribute('aria-pressed', 'true')
    expect(localStorage.getItem('ward.language')).toBe('pt-BR')
    expect(hasPendingChoice()).toBe(true)
    expect(document.documentElement.lang).toBe('pt-BR')
  })
})
