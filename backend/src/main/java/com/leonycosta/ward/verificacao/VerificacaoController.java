package com.leonycosta.ward.verificacao;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

// POST /interno/verificar: o Cloud Scheduler chama a cada minuto, com a chave WARD_CHAVE_INTERNA no cabeçalho
// X-Ward-Chave. É uma chamada de robô, sem login nem CSRF: a chave é a única proteção.
//
// A comparação usa MessageDigest.isEqual, que leva o mesmo tempo acerte ou erre: um equals() comum para no
// primeiro caractere diferente, e medir esse tempo ajudaria a adivinhar a chave aos poucos.
@RestController
public class VerificacaoController {

    private final ServicoVerificacao servico;
    private final byte[] chave;

    public VerificacaoController(ServicoVerificacao servico, @Value("${ward.chave-interna}") String chave) {
        if (chave == null || chave.isBlank()) {
            throw new IllegalStateException("Defina WARD_CHAVE_INTERNA");
        }
        this.servico = servico;
        this.chave = chave.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/interno/verificar")
    public ResponseEntity<Map<String, Boolean>> verificar(
            @RequestHeader(name = "X-Ward-Chave", required = false) String recebida) {
        if (recebida == null || !MessageDigest.isEqual(chave, recebida.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        // false = já havia um ciclo rodando, e este pedido foi ignorado
        return ResponseEntity.ok(Map.of("executado", servico.verificarTudo()));
    }
}
