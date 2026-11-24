import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { project } from '../test/data'
import type { Dashboard } from './types'
import { useSaveOrder } from './queries'

// Saving the order of the cards: the dashboard changes right away, and goes back if the API refuses.
const a = project('A', [])
const b = project('B', [])
const c = project('C', [])

function setup(status: number) {
  const fakeFetch = vi.fn(async () =>
    status === 204
      ? new Response(null, { status })
      : new Response(JSON.stringify({ detail: 'refused' }), { status, headers: { 'Content-Type': 'application/json' } }),
  )
  vi.stubGlobal('fetch', fakeFetch)
  const queries = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } })
  queries.setQueryData<Dashboard>(['dashboard'], { projects: [a, b, c] })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={queries}>{children}</QueryClientProvider>
  const onError = vi.fn()
  const { result } = renderHook(() => useSaveOrder(onError), { wrapper })
  const names = () => queries.getQueryData<Dashboard>(['dashboard'])!.projects.map((p) => p.name)
  return { fakeFetch, result, names, onError }
}

describe('useSaveOrder', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('reorders the dashboard right away and sends every id via PUT', async () => {
    const { fakeFetch, result, names } = setup(204)

    act(() => result.current.mutate([c.id, a.id, b.id]))

    await waitFor(() => expect(names()).toEqual(['C', 'A', 'B']))
    await waitFor(() => expect(fakeFetch).toHaveBeenCalled())
    const [url, options] = fakeFetch.mock.calls[0] as unknown as [string, RequestInit]
    expect(url).toBe('/api/projects/order')
    expect(options.method).toBe('PUT')
    expect(JSON.parse(options.body as string)).toEqual({ ids: [c.id, a.id, b.id] })
  })

  it('a refused order goes back and reports the message', async () => {
    const { result, names, onError } = setup(400)

    act(() => result.current.mutate([c.id, a.id, b.id]))

    await waitFor(() => expect(onError).toHaveBeenCalledWith('refused'))
    expect(names()).toEqual(['A', 'B', 'C'])
  })
})
