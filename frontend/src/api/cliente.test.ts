import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { chamar, ErroApi } from './cliente'

// O cliente HTTP da tela: CSRF nas escritas, 401 manda para o login, erros viram ErroApi com a mensagem do backend.

function resposta(status: number, corpo?: unknown) {
  return new Response(corpo === undefined ? null : JSON.stringify(corpo), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('chamar', () => {
  const fetchFalso = vi.fn()
  const irPara = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchFalso)
    vi.stubGlobal('location', { ...window.location, assign: irPara })
    document.cookie = 'XSRF-TOKEN=token-123'
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    fetchFalso.mockReset()
    irPara.mockReset()
  })

  it('POST envia o cabeçalho X-XSRF-TOKEN com o valor do cookie', async () => {
    fetchFalso.mockResolvedValue(resposta(201, { id: '1' }))

    await chamar('POST', '/api/projetos', { nome: 'Pack' })

    const [url, opcoes] = fetchFalso.mock.calls[0]
    expect(url).toBe('/api/projetos')
    expect(opcoes.method).toBe('POST')
    expect(opcoes.credentials).toBe('same-origin')
    expect(opcoes.headers['X-XSRF-TOKEN']).toBe('token-123')
    expect(opcoes.headers['Content-Type']).toBe('application/json')
    expect(JSON.parse(opcoes.body)).toEqual({ nome: 'Pack' })
  })

  it('GET não envia X-XSRF-TOKEN', async () => {
    fetchFalso.mockResolvedValue(resposta(200, []))

    await chamar('GET', '/api/projetos')

    expect(fetchFalso.mock.calls[0][1].headers['X-XSRF-TOKEN']).toBeUndefined()
  })

  it('devolve o JSON da resposta', async () => {
    fetchFalso.mockResolvedValue(resposta(200, { nome: 'Ana' }))

    await expect(chamar<{ nome: string }>('GET', '/api/eu')).resolves.toEqual({ nome: 'Ana' })
  })

  it('204 devolve undefined', async () => {
    fetchFalso.mockResolvedValue(new Response(null, { status: 204 }))

    await expect(chamar('DELETE', '/api/projetos/1')).resolves.toBeUndefined()
  })

  it('401 manda para a tela de login', async () => {
    fetchFalso.mockResolvedValue(resposta(401, { status: 401, title: 'Não autenticado' }))

    await expect(chamar('GET', '/api/eu')).rejects.toBeInstanceOf(ErroApi)
    expect(irPara).toHaveBeenCalledWith('/entrar')
  })

  it('ProblemDetail vira ErroApi com o detail', async () => {
    fetchFalso.mockResolvedValue(resposta(400, { status: 400, title: 'Bad Request', detail: 'Parte "API": endereço bloqueado' }))

    const erro = await chamar('POST', '/api/projetos', {}).catch((e: unknown) => e)

    expect(erro).toBeInstanceOf(ErroApi)
    expect((erro as ErroApi).status).toBe(400)
    expect((erro as ErroApi).message).toBe('Parte "API": endereço bloqueado')
  })

  it('erro sem corpo vira mensagem genérica', async () => {
    fetchFalso.mockResolvedValue(new Response('falhou', { status: 500 }))

    const erro = await chamar('GET', '/api/projetos').catch((e: unknown) => e)

    expect((erro as ErroApi).status).toBe(500)
    expect((erro as ErroApi).message).toBe('Algo deu errado. Tente de novo.')
  })
})
