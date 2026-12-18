package br.com.arenamatch.repository;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AssinaturaRepository extends JpaRepository<Assinatura, Long> {
    Optional<Assinatura> findByReferencia(UUID referencia);
    Optional<Assinatura> findByContratoExterno(String contratoExterno);
    Optional<Assinatura> findFirstByUsuarioIdAndEstado(Long usuarioId, EstadoAssinatura estado);
    Optional<Assinatura> findFirstByUsuarioIdAndEstadoIn(Long usuarioId, Collection<EstadoAssinatura> estados);
    Optional<Assinatura> findFirstByUsuarioIdOrderByIdDesc(Long usuarioId);
    List<Assinatura> findByUsuarioIdOrderByIdDesc(Long usuarioId);
    List<Assinatura> findByEstadoIn(Collection<EstadoAssinatura> estados);
    long countByEstado(EstadoAssinatura estado);

    @Query("select a.id from Assinatura a where a.estado in :estados and a.pagoAte is not null and a.pagoAte <= :agora")
    List<Long> buscarIdsComPeriodoVencido(Collection<EstadoAssinatura> estados, LocalDateTime agora);

    @Query("""
            select a.id from Assinatura a
             where a.estado = br.com.arenamatch.enums.EstadoAssinatura.PENDENTE
               and a.checkoutExpiraEm is not null and a.checkoutExpiraEm <= :agora
            """)
    List<Long> buscarIdsPendentesComCheckoutVencido(LocalDateTime agora);

    @Query("""
            select a.id from Assinatura a
             where a.modalidade = :modalidade
               and a.estado in :estados
               and a.pagoAte is not null and a.pagoAte > :desde and a.pagoAte <= :ate
            """)
    List<Long> buscarIdsVencendoEntre(ModalidadeAssinatura modalidade, Collection<EstadoAssinatura> estados,
                                      LocalDateTime desde, LocalDateTime ate);
}
