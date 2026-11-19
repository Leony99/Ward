package com.leonycosta.ward.support;

import com.leonycosta.ward.auth.ServicoLoginExterno;
import com.leonycosta.ward.auth.UsuarioLogado;
import com.leonycosta.ward.usuario.Provedor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

// Base dos testes de integração: sobe a aplicação inteira (controllers, segurança, services, JPA)
// ligada ao PostgreSQL descartável do TestcontainersConfig.
// O Spring guarda a aplicação montada e reaproveita entre as classes de teste, então ela sobe uma vez só.
//
// Os testes não apagam o banco entre um e outro: cada teste cria os próprios dados (usuários com e-mail
// único, projetos com nome único), então um teste nunca enxerga nem atrapalha os dados de outro.
@SpringBootTest(properties = {
        // valores só dos testes: não dependem do .env, que não existe no GitHub
        "spring.datasource.password=definida-pelo-testcontainers",
        "spring.jpa.show-sql=false",
        // credenciais falsas dos provedores de login: os testes nunca falam com o GitHub nem com o Google
        "spring.security.oauth2.client.registration.github.client-id=github-teste",
        "spring.security.oauth2.client.registration.github.client-secret=github-teste",
        "spring.security.oauth2.client.registration.google.client-id=google-teste",
        "spring.security.oauth2.client.registration.google.client-secret=google-teste",
        // quem pode entrar nos testes: qualquer e-mail @teste.com e um e-mail com maiúsculas
        "ward.emails-permitidos=@teste.com, Leony@Exemplo.com",
        // chave mestra só dos testes: 32 bytes em Base64 ("chave-de-32-bytes-so-para-testes")
        "ward.chave-mestra=Y2hhdmUtZGUtMzItYnl0ZXMtc28tcGFyYS10ZXN0ZXM=",
        "ward.resend.chave=resend-teste",
        "ward.url-painel=https://ward.teste",
        // chave que o Cloud Scheduler manda em POST /interno/verificar
        "ward.chave-interna=" + IntegrationTest.CHAVE_INTERNA,
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class IntegrationTest {

    protected static final String CHAVE_INTERNA = "chave-interna-dos-testes";

    // MockMvc: faz requisições HTTP direto no Spring, sem abrir porta. Passa pelos mesmos filtros
    // de segurança, controllers e tratamento de erro que uma requisição de verdade.
    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JsonMapper json;

    // ------------------------------------------------------------------ chamadas HTTP

    // quem: o usuário logado (ver comoUsuario) ou null para uma chamada sem login
    protected Resposta chamar(HttpMethod metodo, String caminho, Object corpo, RequestPostProcessor quem) {
        MockHttpServletRequestBuilder req = request(metodo, caminho);
        if (quem != null) {
            req.with(quem);
        }
        if (corpo != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo));
        }
        return executar(req);
    }

    protected Resposta executar(RequestBuilder req) {
        try {
            MvcResult r = mvc.perform(req).andReturn();
            return new Resposta(r.getResponse().getStatus(), r.getResponse().getContentAsString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao chamar " + req, e);
        }
    }

    protected Resposta get(String caminho, RequestPostProcessor quem) {
        return chamar(HttpMethod.GET, caminho, null, quem);
    }

    protected Resposta post(String caminho, Object corpo, RequestPostProcessor quem) {
        return chamar(HttpMethod.POST, caminho, corpo, quem);
    }

    protected Resposta put(String caminho, Object corpo, RequestPostProcessor quem) {
        return chamar(HttpMethod.PUT, caminho, corpo, quem);
    }

    protected Resposta delete(String caminho, RequestPostProcessor quem) {
        return chamar(HttpMethod.DELETE, caminho, null, quem);
    }

    // Monta um corpo JSON: corpo("nome", "Pack", "descricao", "Loja") vira {"nome":"Pack","descricao":"Loja"}
    protected static Map<String, Object> corpo(Object... chavesEValores) {
        Map<String, Object> mapa = new HashMap<>();
        for (int i = 0; i < chavesEValores.length; i += 2) {
            mapa.put((String) chavesEValores[i], chavesEValores[i + 1]);
        }
        return mapa;
    }

    // Texto curto e aleatório para nomes únicos
    protected static String unico() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    // ------------------------------------------------------------------ quem faz a chamada

    @Autowired
    private ServicoLoginExterno servicoLogin;

    // Usuário novo, criado como se tivesse entrado pelo GitHub; devolve o id dele no Ward
    protected UUID novoUsuario() {
        return servicoLogin.entrar(Provedor.GITHUB, "gh-" + unico(), "usuario-" + unico() + "@teste.com", true,
                "Usuário Teste", null);
    }

    // A chamada sai como esse usuário logado (sessão de login simulada) e com o token CSRF,
    // exatamente como o navegador faria depois do login
    protected static RequestPostProcessor comoUsuario(UUID id) {
        RequestPostProcessor login = oauth2Login().attributes(a -> a.put(UsuarioLogado.ATRIBUTO, id.toString()));
        return req -> csrf().postProcessRequest(login.postProcessRequest(req));
    }
}
