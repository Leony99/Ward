package com.leonycosta.ward.cripto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Base64;

// A chave mestra vem de WARD_CHAVE_MESTRA: 32 bytes aleatórios em Base64 (gerar com: openssl rand -base64 32).
// Sem ela, ou com tamanho errado, o Ward não sobe: melhor do que subir e não conseguir ler os destinos salvos.
@Configuration
public class CriptoConfig {

    @Bean
    Cifra cifra(@Value("${ward.chave-mestra}") String chaveBase64) {
        return new Cifra(Base64.getDecoder().decode(chaveBase64.trim()));
    }
}
