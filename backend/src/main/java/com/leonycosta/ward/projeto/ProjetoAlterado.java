package com.leonycosta.ward.projeto;

import java.util.Set;
import java.util.UUID;

// Avisa a verificação que um projeto mudou (criado, editado ou excluído), depois que a mudança foi gravada.
// Quem ouve recarrega a lista de partes vigiadas e esquece o estado das partes que saíram ou trocaram de endereço
// (uma parte com endereço novo começa do zero, sem herdar a queda do endereço antigo).
public record ProjetoAlterado(UUID projetoId, Set<UUID> partesRemovidas, Set<UUID> partesComUrlNova) {
}
