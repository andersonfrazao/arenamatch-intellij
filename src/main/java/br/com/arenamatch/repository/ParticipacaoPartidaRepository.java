package br.com.arenamatch.repository;

import br.com.arenamatch.entity.ParticipacaoPartida;
import java.util.List;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ParticipacaoPartidaRepository extends JpaRepository<ParticipacaoPartida, Long> {
    List<ParticipacaoPartida> findByGestaoPartidaIdOrderByOrdemAsc(Long gestaoPartidaId);

    @Query("""
            SELECT pp FROM ParticipacaoPartida pp
            JOIN pp.gestaoPartida gp
            LEFT JOIN gp.partida p
            LEFT JOIN gp.partidaExterna pe
            WHERE pp.atleta.id = :atletaId
              AND gp.time.id = :timeId
              AND gp.status = br.com.arenamatch.enums.StatusGestaoPartida.PUBLICADO
              AND ((p.id IS NOT NULL
                    AND p.statusPlacar = br.com.arenamatch.enums.StatusPlacar.CONFIRMADO
                    AND p.status NOT IN (br.com.arenamatch.enums.StatusPartida.CANCELADO,
                                         br.com.arenamatch.enums.StatusPartida.EXPIRADO)
                    AND p.dataHora >= :inicio AND p.dataHora < :fim)
                OR (pe.id IS NOT NULL
                    AND pe.canceladaEm IS NULL
                    AND pe.golsMandante IS NOT NULL AND pe.golsVisitante IS NOT NULL
                    AND pe.dataHoraInicio >= :inicio AND pe.dataHoraInicio < :fim))
            ORDER BY COALESCE(p.dataHora, pe.dataHoraInicio) DESC, gp.id DESC
            """)
    Page<ParticipacaoPartida> buscarHistoricoEstatistico(
            @Param("timeId") Long timeId, @Param("atletaId") Long atletaId,
            @Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim,
            Pageable pageable);

    @Query("""
            SELECT pp FROM ParticipacaoPartida pp
            JOIN pp.gestaoPartida gp
            LEFT JOIN gp.partida p
            LEFT JOIN gp.partidaExterna pe
            WHERE gp.time.id = :timeId
              AND gp.status = br.com.arenamatch.enums.StatusGestaoPartida.PUBLICADO
              AND ((p.id IS NOT NULL
                    AND p.statusPlacar = br.com.arenamatch.enums.StatusPlacar.CONFIRMADO
                    AND p.status NOT IN (br.com.arenamatch.enums.StatusPartida.CANCELADO,
                                         br.com.arenamatch.enums.StatusPartida.EXPIRADO)
                    AND p.dataHora >= :inicio AND p.dataHora < :fim)
                OR (pe.id IS NOT NULL
                    AND pe.canceladaEm IS NULL
                    AND pe.golsMandante IS NOT NULL AND pe.golsVisitante IS NOT NULL
                    AND pe.dataHoraInicio >= :inicio AND pe.dataHoraInicio < :fim))
            """)
    List<ParticipacaoPartida> buscarParticipacoesEstatisticas(
            @Param("timeId") Long timeId, @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim);
}
