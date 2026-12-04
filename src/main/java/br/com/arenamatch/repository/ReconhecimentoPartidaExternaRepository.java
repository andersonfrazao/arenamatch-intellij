package br.com.arenamatch.repository;

import br.com.arenamatch.entity.ReconhecimentoPartidaExterna;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReconhecimentoPartidaExternaRepository extends JpaRepository<ReconhecimentoPartidaExterna, Long> {
    List<ReconhecimentoPartidaExterna> findByIdPartidaExternaIn(Collection<Long> idsPartidas);

    /** Ao desfazer o vínculo, as respostas do time sobre os jogos daquele adversário deixam de valer. */
    @Modifying
    @Query(value = """
            DELETE FROM reconhecimento_partida_externa r
            WHERE r.id_time = :timeId
              AND r.id_partida_externa IN (SELECT e.id FROM partida_externa e WHERE e.id_adversario = :adversarioId)
            """, nativeQuery = true)
    int apagarDoAdversario(@Param("adversarioId") Long adversarioId, @Param("timeId") Long timeId);
}
