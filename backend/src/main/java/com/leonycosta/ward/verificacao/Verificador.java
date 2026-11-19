package com.leonycosta.ward.verificacao;

// Confere se uma parte está no ar. Hoje só existe a verificação HTTP (VerificadorHttp); na fase 2 entram as
// integrações com os provedores (Neon, Cloud Run, Cloudflare...), cada uma como uma implementação nova.
// Nunca lança exceção: qualquer problema vira um resultado "fora" com o motivo em erro.
public interface Verificador {

    ResultadoVerificacao verificar(String url);
}
