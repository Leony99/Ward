import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Painel as DadosPainel } from '../api/tipos'
import { pack, parte, projeto } from '../teste/dados'
import { Painel } from './Painel'

// O painel: busca os projetos e o usuário na API e mostra um card por projeto.

const CANAIS = [
  { tipo: 'EMAIL', ativo: true, destinoMascarado: 'leony@teste.com', disponivel: true },
  { tipo: 'DISCORD', ativo: false, destinoMascarado: null, disponivel: true },
  { tipo: 'WHATSAPP', ativo: false, destinoMascarado: null, disponivel: false },
]

// Responde como a API: GET do painel e do usuário; POST, PUT e DELETE só são registrados
function responderCom(painel: DadosPainel) {
  const fetchFalso = vi.fn(async (url: string, opcoes?: RequestInit) => {
    const metodo = opcoes?.method ?? 'GET'
    if (metodo === 'DELETE') return new Response(null, { status: 204 })
    if (url.endsWith('/teste')) return new Response(null, { status: 204 })
    const corpo = url.endsWith('/alertas')
      ? CANAIS
      : metodo !== 'GET'
        ? { id: 'novo', nome: 'x', descricao: null, partes: [] }
        : url === '/api/eu'
          ? { id: '1', email: 'leony@teste.com', nome: 'Leony', avatarUrl: null }
          : painel
    return new Response(JSON.stringify(corpo), { status: 200, headers: { 'Content-Type': 'application/json' } })
  })
  vi.stubGlobal('fetch', fetchFalso)
  return fetchFalso
}

function chamadas(fetchFalso: ReturnType<typeof responderCom>, metodo: string) {
  return fetchFalso.mock.calls.filter(([, opcoes]) => (opcoes?.method ?? 'GET') === metodo)
}

function renderizar() {
  const consultas = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={consultas}>
      <Painel />
    </QueryClientProvider>,
  )
}

describe('Painel', () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-11-19T13:00:00Z') })
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('mostra um card por projeto e o card de adicionar', async () => {
    responderCom({
      ultimaVerificacao: '2026-11-19T12:59:48Z',
      projetos: [pack(), projeto('Portfolio', [parte('Site', 'NO_AR')])],
    })

    renderizar()

    expect(await screen.findByRole('article', { name: 'Pack' })).toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'Portfolio' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /adicionar projeto/i })).toBeInTheDocument()
  })

  it('mostra os totais e a última verificação', async () => {
    responderCom({
      ultimaVerificacao: '2026-11-19T12:59:48Z',
      projetos: [pack(), projeto('Portfolio', [parte('Site', 'NO_AR')])],
    })

    renderizar()

    const resumo = await screen.findByRole('region', { name: 'Resumo do painel' })
    expect(await within(resumo).findByText('2 no ar')).toBeInTheDocument()
    expect(within(resumo).getByText('1 fora')).toBeInTheDocument()
    expect(within(resumo).getByText('1 sem verificação')).toBeInTheDocument()
    expect(within(resumo).getByText(/verificado há 12 s/)).toBeInTheDocument()
  })

  it('mostra quem está logado', async () => {
    responderCom({ ultimaVerificacao: null, projetos: [] })

    renderizar()

    expect(await screen.findByText('Leony')).toBeInTheDocument()
  })

  it('sem projetos mostra só o card de adicionar, com um convite', async () => {
    responderCom({ ultimaVerificacao: null, projetos: [] })

    renderizar()

    expect(await screen.findByText(/nenhum projeto ainda/i)).toBeInTheDocument()
    expect(screen.queryAllByRole('article')).toHaveLength(0)
    expect(screen.getByRole('button', { name: /adicionar projeto/i })).toBeInTheDocument()
  })

  it('+ Novo projeto abre o modal, cria pelo POST e recarrega o painel', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const fetchFalso = responderCom({ ultimaVerificacao: null, projetos: [] })
    renderizar()

    await usuario.click(await screen.findByRole('button', { name: '+ Novo projeto' }))
    await usuario.type(screen.getByLabelText('Nome do projeto'), 'Pack')
    await usuario.type(screen.getByLabelText('Nome da parte 1'), 'Site')
    const getsAntes = chamadas(fetchFalso, 'GET').filter(([url]) => url === '/api/projetos').length
    await usuario.click(screen.getByRole('button', { name: 'Criar projeto' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    const [url, opcoes] = chamadas(fetchFalso, 'POST')[0]
    expect(url).toBe('/api/projetos')
    expect(JSON.parse(opcoes!.body as string).nome).toBe('Pack')
    await waitFor(() =>
      expect(chamadas(fetchFalso, 'GET').filter(([u]) => u === '/api/projetos').length).toBeGreaterThan(getsAntes),
    )
  })

  it('o card Adicionar projeto também abre o modal', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    responderCom({ ultimaVerificacao: null, projetos: [] })
    renderizar()

    await usuario.click(await screen.findByRole('button', { name: /adicionar projeto/i }))

    expect(screen.getByRole('dialog', { name: 'Novo projeto' })).toBeInTheDocument()
  })

  it('Editar do menu abre o modal preenchido e salva pelo PUT', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const projeto = pack()
    const fetchFalso = responderCom({ ultimaVerificacao: null, projetos: [projeto] })
    renderizar()

    await usuario.click(await screen.findByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Editar' }))
    expect(screen.getByLabelText('Nome do projeto')).toHaveValue('Pack')
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    await waitFor(() => expect(chamadas(fetchFalso, 'PUT')).toHaveLength(1))
    expect(chamadas(fetchFalso, 'PUT')[0][0]).toBe('/api/projetos/' + projeto.id)
  })

  it('Excluir do menu pede confirmação e apaga pelo DELETE', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const projeto = pack()
    const fetchFalso = responderCom({ ultimaVerificacao: null, projetos: [projeto] })
    renderizar()

    await usuario.click(await screen.findByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Excluir' }))
    await usuario.type(screen.getByLabelText(/digite pack para confirmar/i), 'Pack')
    await usuario.click(screen.getByRole('button', { name: 'Excluir projeto' }))

    await waitFor(() => expect(chamadas(fetchFalso, 'DELETE')).toHaveLength(1))
    expect(chamadas(fetchFalso, 'DELETE')[0][0]).toBe('/api/projetos/' + projeto.id)
  })

  it('Notificações do menu carrega os canais, salva pelo PUT e testa pelo POST', async () => {
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const projeto = pack()
    const fetchFalso = responderCom({ ultimaVerificacao: null, projetos: [projeto] })
    renderizar()

    await usuario.click(await screen.findByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Notificações' }))
    expect(await screen.findByRole('switch', { name: 'E-mail' })).toBeChecked()

    await usuario.click(screen.getByRole('button', { name: 'Enviar teste por E-mail' }))
    await waitFor(() =>
      expect(chamadas(fetchFalso, 'POST').map(([u]) => u)).toContain(`/api/projetos/${projeto.id}/alertas/EMAIL/teste`),
    )

    await usuario.click(screen.getByRole('switch', { name: 'Discord' }))
    await usuario.type(screen.getByLabelText('Webhook do Discord'), 'https://discord.com/api/webhooks/1/abc')
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    await waitFor(() => expect(chamadas(fetchFalso, 'PUT')).toHaveLength(1))
    const [url, opcoes] = chamadas(fetchFalso, 'PUT')[0]
    expect(url).toBe(`/api/projetos/${projeto.id}/alertas`)
    expect(JSON.parse(opcoes!.body as string)).toContainEqual({
      tipo: 'DISCORD',
      ativo: true,
      destino: 'https://discord.com/api/webhooks/1/abc',
    })
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  })
})
