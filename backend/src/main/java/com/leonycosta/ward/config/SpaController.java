package com.leonycosta.ward.config;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

// As telas do Ward (o build do frontend) ficam em static/ dentro do jar, e o Spring serve esses arquivos sozinho
// (/ → index.html, /assets/... → os .js e .css). Mas as rotas do React, como /entrar, não são arquivos: num F5
// nelas, o Spring devolveria 404. Aqui elas recebem o index.html, e o React decide qual tela mostrar.
//
// Só caminhos de um nível e sem ponto (ponto = arquivo, como /favicon.svg). Os caminhos do próprio Spring
// (api, oauth2, login, interno, actuator, error) nunca viram tela.
@Controller
public class SpaController {

    private static final Set<String> DO_SPRING = Set.of("api", "oauth2", "login", "interno", "actuator", "error");

    @GetMapping("/{caminho:[^.]+}")
    public String tela(@PathVariable String caminho) {
        if (DO_SPRING.contains(caminho)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "forward:/index.html";
    }
}
