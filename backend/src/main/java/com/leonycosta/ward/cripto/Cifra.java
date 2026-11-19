package com.leonycosta.ward.cripto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

// Cifra e decifra textos sensíveis guardados no banco (ex.: o webhook do Discord, que funciona como uma senha:
// quem tem a URL posta no canal).
//
// AES-GCM com chave de 256 bits. Cada cifragem usa um IV (número aleatório de 12 bytes) novo, gravado no começo
// do resultado: [IV 12 bytes][texto cifrado + tag de 16 bytes]. A tag garante que ninguém alterou o dado:
// um byte mudado faz o decifrar falhar, em vez de devolver lixo.
//
// A chave mestra vem de WARD_CHAVE_MESTRA (Secret Manager em produção) e nunca fica no código nem no banco.
public class Cifra {

    private static final String ALGORITMO = "AES/GCM/NoPadding";
    private static final int TAMANHO_IV = 12;
    private static final int TAMANHO_TAG_BITS = 128;

    private final SecretKeySpec chave;
    private final SecureRandom aleatorio = new SecureRandom();

    public Cifra(byte[] chave) {
        if (chave == null || chave.length != 32) {
            throw new IllegalArgumentException("A chave mestra precisa ter 32 bytes (256 bits)");
        }
        this.chave = new SecretKeySpec(chave, "AES");
    }

    public byte[] cifrar(String texto) {
        try {
            byte[] iv = new byte[TAMANHO_IV];
            aleatorio.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITMO);
            cipher.init(Cipher.ENCRYPT_MODE, chave, new GCMParameterSpec(TAMANHO_TAG_BITS, iv));
            byte[] cifrado = cipher.doFinal(texto.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(iv.length + cifrado.length).put(iv).put(cifrado).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao cifrar", e);
        }
    }

    public String decifrar(byte[] dados) {
        try {
            Cipher cipher = Cipher.getInstance(ALGORITMO);
            cipher.init(Cipher.DECRYPT_MODE, chave, new GCMParameterSpec(TAMANHO_TAG_BITS, dados, 0, TAMANHO_IV));
            byte[] texto = cipher.doFinal(dados, TAMANHO_IV, dados.length - TAMANHO_IV);
            return new String(texto, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // não inclui o dado na mensagem: ele é justamente o que se quer proteger
            throw new IllegalStateException("Falha ao decifrar: dado alterado ou chave errada", e);
        }
    }
}
