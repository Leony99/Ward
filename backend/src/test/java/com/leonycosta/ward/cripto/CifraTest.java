package com.leonycosta.ward.cripto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Os destinos dos alertas (ex.: o webhook do Discord, que funciona como uma senha) ficam cifrados no banco.
class CifraTest {

    private static final byte[] CHAVE = "chave-de-32-bytes-so-para-testes".getBytes(StandardCharsets.UTF_8);

    @Test
    void idaEVolta() {
        Cifra cifra = new Cifra(CHAVE);

        byte[] cifrado = cifra.cifrar("https://discord.com/api/webhooks/123/abc");

        assertThat(cifra.decifrar(cifrado)).isEqualTo("https://discord.com/api/webhooks/123/abc");
        assertThat(new String(cifrado, StandardCharsets.ISO_8859_1)).doesNotContain("discord");
    }

    @Test
    void doisCifradosDoMesmoTextoSaoDiferentes() {
        Cifra cifra = new Cifra(CHAVE);

        assertThat(cifra.cifrar("mesmo texto")).isNotEqualTo(cifra.cifrar("mesmo texto"));
    }

    @Test
    void dadoAlteradoFalha() {
        Cifra cifra = new Cifra(CHAVE);
        byte[] cifrado = cifra.cifrar("segredo");
        cifrado[cifrado.length - 1] ^= 1;

        assertThatThrownBy(() -> cifra.decifrar(cifrado)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void outraChaveNaoDecifra() {
        byte[] cifrado = new Cifra(CHAVE).cifrar("segredo");
        Cifra outra = new Cifra("outra-chave-de-32-bytes-p-testes".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> outra.decifrar(cifrado)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void chaveDeTamanhoErradoFalha() {
        assertThatThrownBy(() -> new Cifra(new byte[16])).isInstanceOf(IllegalArgumentException.class);
    }
}
