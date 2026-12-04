package br.com.arenamatch.repository;

import br.com.arenamatch.entity.SolicitacaoVinculo;
import br.com.arenamatch.enums.StatusVinculo;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SolicitacaoVinculoRepository extends JpaRepository<SolicitacaoVinculo, Long> {

    @Query("""
            select distinct s from SolicitacaoVinculo s
            join fetch s.timeOrigem join fetch s.timeDestino left join fetch s.adversarios
            where s.timeDestino.id = :timeId and s.status = :status
            order by s.criadaEm desc
            """)
    List<SolicitacaoVinculo> buscarRecebidas(@Param("timeId") Long timeId, @Param("status") StatusVinculo status);

    @Query("""
            select distinct s from SolicitacaoVinculo s
            join fetch s.timeOrigem join fetch s.timeDestino left join fetch s.adversarios
            where s.timeOrigem.id = :timeId and s.status = :status
            order by s.criadaEm desc
            """)
    List<SolicitacaoVinculo> buscarEnviadas(@Param("timeId") Long timeId, @Param("status") StatusVinculo status);

    long countByTimeDestinoIdAndStatus(Long timeId, StatusVinculo status);

    /** Pedidos pendentes que já levam algum destes adversários (um adversário só pode estar em um pedido aberto). */
    @Query("""
            select distinct s from SolicitacaoVinculo s join s.adversarios a
            where a.id in :ids and s.status = br.com.arenamatch.enums.StatusVinculo.PENDENTE
            """)
    List<SolicitacaoVinculo> buscarPendentesComAdversarios(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SolicitacaoVinculo s where s.id = :id")
    Optional<SolicitacaoVinculo> travarPorId(@Param("id") Long id);
}
