package com.leonycosta.ward.alerta;

import com.leonycosta.ward.verificacao.ParteVigiada;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

// Manda um alerta (caiu ou voltou) por todos os canais ligados do projeto.
// Um canal que falha não impede os outros nem o ciclo de verificação: o erro vai só para o log, sem o destino.
@Service
public class ServicoAlerta {

    private static final Logger log = LoggerFactory.getLogger(ServicoAlerta.class);

    private final CanalAlertaRepository canais;
    private final ServicoCanais servicoCanais;

    public ServicoAlerta(CanalAlertaRepository canais, ServicoCanais servicoCanais) {
        this.canais = canais;
        this.servicoCanais = servicoCanais;
    }

    public void enviar(ParteVigiada parte, TipoAlerta tipo, Integer codigoHttp, String erro, Instant em,
                       Duration foraPor) {
        MensagemAlerta mensagem = new MensagemAlerta(tipo, parte.projetoNome(), parte.parteNome(), parte.url(),
                codigoHttp, erro, em, foraPor);
        for (CanalAlerta canal : canais.findAllByProjetoId(parte.projetoId())) {
            if (!canal.isAtivo() || !canal.getTipo().disponivel()) {
                continue;
            }
            try {
                String destino = servicoCanais.destino(canal, parte.usuarioId());
                servicoCanais.notificador(canal.getTipo()).enviar(destino, mensagem);
            } catch (RuntimeException e) {
                log.warn("Alerta {} de \"{}\" no projeto {} não foi enviado por {}: {}", tipo, parte.parteNome(),
                        parte.projetoId(), canal.getTipo(), e.getMessage());
            }
        }
    }
}
