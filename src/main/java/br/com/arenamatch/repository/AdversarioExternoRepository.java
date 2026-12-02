package br.com.arenamatch.repository;

import br.com.arenamatch.entity.AdversarioExterno;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdversarioExternoRepository extends JpaRepository<AdversarioExterno, Long> {
    Optional<AdversarioExterno> findByTimeIdAndNomeNormalizado(Long timeId, String nomeNormalizado);
    List<AdversarioExterno> findByTimeIdOrderByNomeAsc(Long timeId);

    Optional<AdversarioExterno> findByCodigoConvite(String codigoConvite);
    boolean existsByCodigoConvite(String codigoConvite);

    /** Adversários do time, travados para pedir, aceitar ou desfazer o vínculo sem corrida (ARENA-73). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AdversarioExterno a where a.id in :ids order by a.id")
    List<AdversarioExterno> travarPorIds(@Param("ids") Collection<Long> ids);

    /** Adversários de outros times vinculados a este time, com o dono dos registros (ARENA-73). */
    @Query("""
            select a from AdversarioExterno a join fetch a.time
            where a.timeVinculado.id = :timeId
            order by a.time.nome, a.nome
            """)
    List<AdversarioExterno> buscarVinculadosAoTime(@Param("timeId") Long timeId);

    /**
     * Adversários do time com o total de jogos ativos (não cancelados) registrados contra cada um. Linha:
     * [AdversarioExterno, Long jogos].
     */
    @Query("""
            select a, count(p.id) from AdversarioExterno a
            left join a.timeVinculado
            left join PartidaExterna p on p.adversario = a and p.canceladaEm is null
            where a.time.id = :timeId
            group by a
            order by lower(a.nome)
            """)
    List<Object[]> listarComTotalDeJogos(@Param("timeId") Long timeId);
}
