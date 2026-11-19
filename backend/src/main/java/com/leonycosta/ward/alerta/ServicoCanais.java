package com.leonycosta.ward.alerta;

import com.leonycosta.ward.alerta.dto.CanalPedido;
import com.leonycosta.ward.alerta.dto.CanalResposta;
import com.leonycosta.ward.config.NaoEncontradoException;
import com.leonycosta.ward.config.RegraVioladaException;
import com.leonycosta.ward.cripto.Cifra;
import com.leonycosta.ward.projeto.Projeto;
import com.leonycosta.ward.projeto.ProjetoRepository;
import com.leonycosta.ward.usuario.UsuarioRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Os canais de alerta de cada projeto: quais estão ligados e para onde mandam.
//
//   - O WhatsApp aparece na lista, mas não pode ser ligado (400).
//   - O webhook do Discord precisa ser do Discord (https://discord.com/api/webhooks/..., também ptb. e canary.,
//     com ?thread_id= opcional para postar num tópico). Além de evitar erro
//     de digitação, impede que o campo vire um jeito de fazer o Ward chamar outro endereço qualquer.
//   - Os destinos ficam cifrados (Cifra) e só voltam mascarados para a tela.
//   - O e-mail sem destino usa o e-mail da conta do dono do projeto.
@Service
public class ServicoCanais {

    private static final Pattern WEBHOOK_DISCORD =
            Pattern.compile("^https://((ptb|canary)\\.)?(discord\\.com|discordapp\\.com)/api/webhooks/\\d+/[\\w-]+(\\?thread_id=\\d+)?$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final CanalAlertaRepository canais;
    private final ProjetoRepository projetos;
    private final UsuarioRepository usuarios;
    private final Cifra cifra;
    private final ObjectProvider<Notificador> notificadores;
    private final Clock relogio;

    public ServicoCanais(CanalAlertaRepository canais, ProjetoRepository projetos, UsuarioRepository usuarios,
                         Cifra cifra, ObjectProvider<Notificador> notificadores, Clock relogio) {
        this.canais = canais;
        this.projetos = projetos;
        this.usuarios = usuarios;
        this.cifra = cifra;
        this.notificadores = notificadores;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public List<CanalResposta> listar(UUID usuarioId, UUID projetoId) {
        Projeto projeto = doUsuario(usuarioId, projetoId);
        return respostas(projeto);
    }

    @Transactional
    public List<CanalResposta> salvar(UUID usuarioId, UUID projetoId, List<CanalPedido> pedidos) {
        Projeto projeto = doUsuario(usuarioId, projetoId);
        Map<TipoCanal, CanalAlerta> salvos = porTipo(projetoId);

        for (CanalPedido pedido : pedidos) {
            if (pedido.ativo() && !pedido.tipo().disponivel()) {
                throw new RegraVioladaException("O WhatsApp ainda não está disponível.");
            }
            CanalAlerta canal = salvos.computeIfAbsent(pedido.tipo(), tipo -> new CanalAlerta(projetoId, tipo));
            String destino = pedido.destino() == null ? null : pedido.destino().trim();

            switch (pedido.tipo()) {
                case EMAIL -> {
                    if (destino != null && !destino.isEmpty() && !EMAIL.matcher(destino).matches()) {
                        throw new RegraVioladaException("E-mail inválido.");
                    }
                    // vazio = volta a usar o e-mail da conta; nulo = mantém o que estava
                    if (destino != null) {
                        canal.setDestinoCifrado(destino.isEmpty() ? null : cifra.cifrar(destino.toLowerCase()));
                    }
                }
                case DISCORD -> {
                    if (destino != null && !destino.isEmpty()) {
                        if (!WEBHOOK_DISCORD.matcher(destino).matches()) {
                            throw new RegraVioladaException(
                                    "Use a URL de webhook do Discord (https://discord.com/api/webhooks/...).");
                        }
                        canal.setDestinoCifrado(cifra.cifrar(destino));
                    }
                    if (pedido.ativo() && canal.getDestinoCifrado() == null) {
                        throw new RegraVioladaException("Informe a URL do webhook do Discord.");
                    }
                }
                case WHATSAPP -> {
                    // ainda sem destino: o canal só pode ficar desligado
                }
            }
            canal.setAtivo(pedido.ativo());
            canais.save(canal);
        }
        return respostas(projeto);
    }

    // Envia uma mensagem de teste pelo canal. 400 se o canal estiver desligado; FalhaNoEnvio (502) se o canal recusar.
    @Transactional(readOnly = true)
    public void enviarTeste(UUID usuarioId, UUID projetoId, TipoCanal tipo) {
        Projeto projeto = doUsuario(usuarioId, projetoId);
        CanalAlerta canal = porTipo(projetoId).get(tipo);
        if (canal == null || !canal.isAtivo() || !tipo.disponivel()) {
            throw new RegraVioladaException("Ligue e salve o canal antes de enviar um teste.");
        }
        MensagemAlerta mensagem = new MensagemAlerta(TipoAlerta.TESTE, projeto.getNome(), null, null, null, null,
                relogio.instant(), null);
        notificador(tipo).enviar(destino(canal, projeto.getUsuarioId()), mensagem);
    }

    // O destino real (decifrado) de um canal; e-mail sem destino = e-mail da conta
    String destino(CanalAlerta canal, UUID donoId) {
        if (canal.getDestinoCifrado() != null) {
            return cifra.decifrar(canal.getDestinoCifrado());
        }
        return canal.getTipo() == TipoCanal.EMAIL ? emailDaConta(donoId) : null;
    }

    Notificador notificador(TipoCanal tipo) {
        return notificadores.orderedStream()
                .filter(n -> n.tipo() == tipo)
                .findFirst()
                .orElseThrow(() -> new FalhaNoEnvio("Nenhum notificador para " + tipo));
    }

    private List<CanalResposta> respostas(Projeto projeto) {
        Map<TipoCanal, CanalAlerta> salvos = porTipo(projeto.getId());
        return Arrays.stream(TipoCanal.values())
                .map(tipo -> {
                    CanalAlerta canal = salvos.get(tipo);
                    boolean ativo = canal != null && canal.isAtivo();
                    return new CanalResposta(tipo, ativo, mascarado(tipo, canal, projeto.getUsuarioId()), tipo.disponivel());
                })
                .toList();
    }

    private String mascarado(TipoCanal tipo, CanalAlerta canal, UUID donoId) {
        return switch (tipo) {
            case EMAIL -> canal != null && canal.getDestinoCifrado() != null
                    ? cifra.decifrar(canal.getDestinoCifrado())
                    : emailDaConta(donoId);
            case DISCORD -> {
                if (canal == null || canal.getDestinoCifrado() == null) {
                    yield null;
                }
                String webhook = cifra.decifrar(canal.getDestinoCifrado());
                yield "…/" + webhook.substring(Math.max(0, webhook.length() - 6));
            }
            case WHATSAPP -> null;
        };
    }

    private String emailDaConta(UUID usuarioId) {
        return usuarios.findById(usuarioId).orElseThrow().getEmail();
    }

    private Map<TipoCanal, CanalAlerta> porTipo(UUID projetoId) {
        return canais.findAllByProjetoId(projetoId).stream()
                .collect(Collectors.toMap(CanalAlerta::getTipo, Function.identity()));
    }

    private Projeto doUsuario(UUID usuarioId, UUID projetoId) {
        return projetos.findByIdAndUsuarioId(projetoId, usuarioId)
                .orElseThrow(() -> new NaoEncontradoException("Projeto não encontrado."));
    }
}
