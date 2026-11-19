package com.leonycosta.ward.projeto;

import com.leonycosta.ward.config.NaoEncontradoException;
import com.leonycosta.ward.config.RegraVioladaException;
import com.leonycosta.ward.projeto.dto.PainelResposta;
import com.leonycosta.ward.projeto.dto.ParteResposta;
import com.leonycosta.ward.projeto.dto.PartePedido;
import com.leonycosta.ward.projeto.dto.ProjetoPedido;
import com.leonycosta.ward.projeto.dto.ProjetoResposta;
import com.leonycosta.ward.verificacao.EnderecoBloqueadoException;
import com.leonycosta.ward.verificacao.ProtecaoSsrf;
import com.leonycosta.ward.verificacao.ConsultaStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// Regras dos projetos:
//   - cada usuário só vê e mexe nos próprios projetos (o de outra pessoa responde 404);
//   - até ward.partes.maximo partes por projeto (projetos não têm limite);
//   - todo endereço passa pela ProtecaoSsrf antes de ser salvo;
//   - editar substitui a lista de partes: as que vêm com id continuam (mesmo id), as sem id são novas,
//     as que não vieram são apagadas.
// Depois de cada mudança, publica ProjetoAlterado para a verificação se atualizar.
@Service
public class ServicoProjeto {

    private final ProjetoRepository projetos;
    private final ProtecaoSsrf protecao;
    private final ApplicationEventPublisher eventos;
    private final ConsultaStatus status;
    private final int maximoDePartes;

    public ServicoProjeto(ProjetoRepository projetos, ProtecaoSsrf protecao, ApplicationEventPublisher eventos,
                          ConsultaStatus status, @Value("${ward.partes.maximo}") int maximoDePartes) {
        this.projetos = projetos;
        this.protecao = protecao;
        this.eventos = eventos;
        this.status = status;
        this.maximoDePartes = maximoDePartes;
    }

    @Transactional(readOnly = true)
    public PainelResposta painel(UUID usuarioId) {
        List<ProjetoResposta> lista = projetos.findAllByUsuarioIdOrderByCriadoEm(usuarioId).stream()
                .map(this::resposta)
                .toList();
        return new PainelResposta(status.ultimaVerificacao(), lista);
    }

    @Transactional
    public ProjetoResposta criar(UUID usuarioId, ProjetoPedido pedido) {
        validar(pedido);
        Projeto projeto = new Projeto(usuarioId);
        aplicar(projeto, pedido);
        projetos.save(projeto);
        eventos.publishEvent(new ProjetoAlterado(projeto.getId(), Set.of(), Set.of()));
        return resposta(projeto);
    }

    @Transactional
    public ProjetoResposta editar(UUID usuarioId, UUID projetoId, ProjetoPedido pedido) {
        Projeto projeto = doUsuario(usuarioId, projetoId);
        validar(pedido);
        Map<UUID, Parte> existentes = projeto.getPartes().stream()
                .collect(Collectors.toMap(Parte::getId, Function.identity()));
        Map<UUID, String> urlsAntes = projeto.getPartes().stream()
                .filter(p -> p.getUrl() != null)
                .collect(Collectors.toMap(Parte::getId, Parte::getUrl));

        for (PartePedido p : pedido.partes()) {
            if (p.id() != null && !existentes.containsKey(p.id())) {
                throw new RegraVioladaException("A parte \"" + p.nome() + "\" não pertence a este projeto.");
            }
        }
        Set<UUID> mantidas = pedido.partes().stream().map(PartePedido::id).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<UUID> removidas = new HashSet<>(existentes.keySet());
        removidas.removeAll(mantidas);

        aplicar(projeto, pedido);
        projeto.setAtualizadoEm(Instant.now());
        projetos.saveAndFlush(projeto);

        Set<UUID> comUrlNova = projeto.getPartes().stream()
                .filter(p -> urlsAntes.containsKey(p.getId()) && !Objects.equals(urlsAntes.get(p.getId()), p.getUrl()))
                .map(Parte::getId)
                .collect(Collectors.toSet());
        eventos.publishEvent(new ProjetoAlterado(projeto.getId(), removidas, comUrlNova));
        return resposta(projeto);
    }

    @Transactional
    public void excluir(UUID usuarioId, UUID projetoId) {
        Projeto projeto = doUsuario(usuarioId, projetoId);
        Set<UUID> partes = projeto.getPartes().stream().map(Parte::getId).collect(Collectors.toSet());
        projetos.delete(projeto);
        eventos.publishEvent(new ProjetoAlterado(projetoId, partes, Set.of()));
    }

    private Projeto doUsuario(UUID usuarioId, UUID projetoId) {
        return projetos.findByIdAndUsuarioId(projetoId, usuarioId)
                .orElseThrow(() -> new NaoEncontradoException("Projeto não encontrado."));
    }

    private void validar(ProjetoPedido pedido) {
        if (pedido.partes().size() > maximoDePartes) {
            throw new RegraVioladaException("Um projeto pode ter no máximo " + maximoDePartes + " partes.");
        }
        for (PartePedido p : pedido.partes()) {
            String url = limpar(p.url());
            if (url == null) {
                continue;
            }
            try {
                protecao.validar(URI.create(url));
            } catch (EnderecoBloqueadoException | IllegalArgumentException e) {
                throw new RegraVioladaException("Parte \"" + p.nome() + "\": endereço inválido ou bloqueado. "
                        + "Use um endereço público começando com http:// ou https://.");
            }
        }
    }

    // Copia o pedido para o projeto, na ordem da lista. As partes que não vieram saem da lista e
    // o orphanRemoval apaga do banco.
    private static void aplicar(Projeto projeto, ProjetoPedido pedido) {
        projeto.setNome(pedido.nome().trim());
        projeto.setDescricao(limpar(pedido.descricao()));

        Map<UUID, Parte> existentes = projeto.getPartes().stream()
                .collect(Collectors.toMap(Parte::getId, Function.identity()));
        List<Parte> novaLista = new ArrayList<>();
        for (int i = 0; i < pedido.partes().size(); i++) {
            PartePedido p = pedido.partes().get(i);
            Parte parte = p.id() != null ? existentes.get(p.id()) : new Parte(projeto);
            parte.setNome(p.nome().trim());
            parte.setProvedorRotulo(limpar(p.provedorRotulo()));
            parte.setUrl(limpar(p.url()));
            parte.setPosicao(i);
            novaLista.add(parte);
        }
        projeto.getPartes().removeIf(parte -> !novaLista.contains(parte));
        novaLista.stream().filter(parte -> !projeto.getPartes().contains(parte)).forEach(projeto.getPartes()::add);
        projeto.getPartes().sort(Comparator.comparingInt(Parte::getPosicao));
    }

    private static String limpar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }

    // O status de cada parte vem da memória das verificações (ConsultaStatus), não do banco
    private ProjetoResposta resposta(Projeto projeto) {
        List<ParteResposta> partes = projeto.getPartes().stream()
                .sorted(Comparator.comparingInt(Parte::getPosicao))
                .map(p -> {
                    ConsultaStatus.ParteStatus s = status.de(p.getId(), p.getUrl());
                    return new ParteResposta(p.getId(), p.getNome(), p.getProvedorRotulo(), p.getUrl(), p.getPosicao(),
                            s.status(), s.codigoHttp(), s.latenciaMs(), s.erro(), s.verificadoEm());
                })
                .toList();
        return new ProjetoResposta(projeto.getId(), projeto.getNome(), projeto.getDescricao(), partes);
    }
}
