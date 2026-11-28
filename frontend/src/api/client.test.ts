import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { ApiError, call } from './client'

// The screen's HTTP client: CSRF on writes, the screen language in Accept-Language, 401 goes to sign-in,
// errors become ApiError with the backend's message.

function response(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('call', () => {
  const fakeFetch = vi.fn()
  const goTo = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fakeFetch)
    vi.stubGlobal('location', { ...window.location, assign: goTo })
    document.cookie = 'XSRF-TOKEN=token-123'
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    fakeFetch.mockReset()
    goTo.mockReset()
  })

  it('POST sends the X-XSRF-TOKEN header with the cookie value', async () => {
    fakeFetch.mockResolvedValue(response(201, { id: '1' }))

    await call('POST', '/api/projects', { name: 'Shop' })

    const [url, options] = fakeFetch.mock.calls[0]
    expect(url).toBe('/api/projects')
    expect(options.method).toBe('POST')
    expect(options.credentials).toBe('same-origin')
    expect(options.headers['X-XSRF-TOKEN']).toBe('token-123')
    expect(options.headers['Content-Type']).toBe('application/json')
    expect(JSON.parse(options.body)).toEqual({ name: 'Shop' })
  })

  it('GET does not send X-XSRF-TOKEN', async () => {
    fakeFetch.mockResolvedValue(response(200, []))

    await call('GET', '/api/projects')

    expect(fakeFetch.mock.calls[0][1].headers['X-XSRF-TOKEN']).toBeUndefined()
  })

  it('sends the screen language, so errors come back in it', async () => {
    fakeFetch.mockImplementation(async () => response(200, []))
    await call('GET', '/api/projects')
    await i18n.changeLanguage('pt-BR')
    await call('GET', '/api/projects')

    expect(fakeFetch.mock.calls[0][1].headers['Accept-Language']).toBe('en')
    expect(fakeFetch.mock.calls[1][1].headers['Accept-Language']).toBe('pt-BR')
  })

  it('returns the response JSON', async () => {
    fakeFetch.mockResolvedValue(response(200, { name: 'Ana' }))

    await expect(call<{ name: string }>('GET', '/api/me')).resolves.toEqual({ name: 'Ana' })
  })

  it('204 returns undefined', async () => {
    fakeFetch.mockResolvedValue(new Response(null, { status: 204 }))

    await expect(call('DELETE', '/api/projects/1')).resolves.toBeUndefined()
  })

  it('401 goes to the sign-in screen', async () => {
    fakeFetch.mockResolvedValue(response(401, { status: 401, title: 'Unauthorized' }))

    await expect(call('GET', '/api/me')).rejects.toBeInstanceOf(ApiError)
    expect(goTo).toHaveBeenCalledWith('/sign-in')
  })

  it('ProblemDetail becomes ApiError with the detail', async () => {
    fakeFetch.mockResolvedValue(response(400, { status: 400, title: 'Bad Request', detail: 'Component "API": blocked address' }))

    const error = await call('POST', '/api/projects', {}).catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(400)
    expect((error as ApiError).message).toBe('Component "API": blocked address')
  })

  it('error without a body becomes a generic message in the screen language', async () => {
    fakeFetch.mockResolvedValue(new Response('failed', { status: 500 }))
    const english = await call('GET', '/api/projects').catch((e: unknown) => e)
    await i18n.changeLanguage('pt-BR')
    fakeFetch.mockResolvedValue(new Response('failed', { status: 500 }))
    const portuguese = await call('GET', '/api/projects').catch((e: unknown) => e)

    expect((english as ApiError).status).toBe(500)
    expect((english as ApiError).message).toBe('Something went wrong. Try again.')
    expect((portuguese as ApiError).message).toBe('Algo deu errado. Tente de novo.')
  })
})
