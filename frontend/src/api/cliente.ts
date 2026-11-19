// Todas as chamadas da tela para a API passam por aqui.
//
//   - Mesma origem (o Spring serve a tela em produção; o Vite repassa no desenvolvimento): o cookie de sessão
//     vai sozinho.
//   - CSRF: nas escritas, o valor do cookie XSRF-TOKEN volta no cabeçalho X-XSRF-TOKEN. Sem isso o Spring
//     recusa (403), e é isso que impede outro site de fazer o seu navegador mandar um POST para o Ward.
//   - 401: a sessão acabou; volta para o login.
//   - Erros vêm em ProblemDetail ({status, title, detail}): o detail vira a mensagem do ErroApi.

export type Metodo = 'GET' | 'POST' | 'PUT' | 'DELETE'

export class ErroApi extends Error {
  readonly status: number

  constructor(status: number, mensagem: string) {
    super(mensagem)
    this.name = 'ErroApi'
    this.status = status
  }
}

const MENSAGEM_GENERICA = 'Algo deu errado. Tente de novo.'

function cookie(nome: string): string | undefined {
  const par = document.cookie.split('; ').find((c) => c.startsWith(nome + '='))
  return par ? decodeURIComponent(par.slice(nome.length + 1)) : undefined
}

export async function chamar<T = unknown>(metodo: Metodo, caminho: string, corpo?: unknown): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (corpo !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (metodo !== 'GET') {
    const token = cookie('XSRF-TOKEN')
    if (token) {
      headers['X-XSRF-TOKEN'] = token
    }
  }

  const resposta = await fetch(caminho, {
    method: metodo,
    credentials: 'same-origin',
    headers,
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
  })

  if (resposta.status === 401) {
    window.location.assign('/entrar')
    throw new ErroApi(401, 'Sua sessão acabou. Entre de novo.')
  }
  if (!resposta.ok) {
    throw new ErroApi(resposta.status, await mensagemDeErro(resposta))
  }
  if (resposta.status === 204) {
    return undefined as T
  }
  return (await resposta.json()) as T
}

async function mensagemDeErro(resposta: Response): Promise<string> {
  try {
    const problema = (await resposta.json()) as { detail?: string; title?: string }
    return problema.detail || problema.title || MENSAGEM_GENERICA
  } catch {
    return MENSAGEM_GENERICA
  }
}
