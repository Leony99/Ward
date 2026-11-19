package com.leonycosta.ward.projeto;

import com.leonycosta.ward.verificacao.ParteVigiada;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ParteRepository extends JpaRepository<Parte, UUID> {

    // Todas as partes com endereço, de todos os projetos: é a lista que o ciclo de verificação percorre
    @Query("""
            select new com.leonycosta.ward.verificacao.ParteVigiada(p.id, p.nome, p.url, pr.id, pr.nome, pr.usuarioId)
            from Parte p join p.projeto pr
            where p.url is not null
            """)
    List<ParteVigiada> partesVigiadas();
}
