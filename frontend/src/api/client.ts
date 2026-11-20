import i18n from '../i18n'

// Every call from the screen to the API goes through here.
//
//   - Same origin (Spring serves the screen in production; Vite forwards in development): the session cookie goes
//     along by itself.
//   - CSRF: on writes, the value of the XSRF-TOKEN cookie goes back in the X-XSRF-TOKEN header. Without it Spring
//     refuses (403), and that is what stops another site from making your browser POST to Ward.
//   - Accept-Language: the screen's language, so error messages come back in it.
//   - 401: the session ended; back to sign-in.
//   - Errors come as ProblemDetail ({status, title, detail}): the detail becomes the ApiError message.

export type Method = 'GET' | 'POST' | 'PUT' | 'DELETE'

export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

function cookie(name: string): string | undefined {
  const pair = document.cookie.split('; ').find((c) => c.startsWith(name + '='))
  return pair ? decodeURIComponent(pair.slice(name.length + 1)) : undefined
}

export async function call<T = unknown>(method: Method, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json', 'Accept-Language': i18n.language }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (method !== 'GET') {
    const token = cookie('XSRF-TOKEN')
    if (token) {
      headers['X-XSRF-TOKEN'] = token
    }
  }

  const response = await fetch(path, {
    method,
    credentials: 'same-origin',
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })

  if (response.status === 401) {
    window.location.assign('/sign-in')
    throw new ApiError(401, i18n.t('errors.sessionEnded'))
  }
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response))
  }
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const problem = (await response.json()) as { detail?: string; title?: string }
    return problem.detail || problem.title || i18n.t('errors.generic')
  } catch {
    return i18n.t('errors.generic')
  }
}
