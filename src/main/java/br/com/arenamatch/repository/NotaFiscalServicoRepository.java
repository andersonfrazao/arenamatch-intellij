package br.com.arenamatch.repository;

import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.enums.StatusNotaFiscal;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface NotaFiscalServicoRepository extends JpaRepository<NotaFiscalServico, Long> {
    Optional<NotaFiscalServico> findByCobrancaId(Long cobrancaId);
    boolean existsByChaveAcessoAndIdNot(String chaveAcesso, Long id);
    List<NotaFiscalServico> findByUsuarioIdOrderByCriadoEmDesc(Long usuarioId);
    long countByStatus(StatusNotaFiscal status);
    List<NotaFiscalServico> findByStatusOrderByIdAsc(StatusNotaFiscal status);
    long countByStatusInAndAtualizadoEmBefore(Collection<StatusNotaFiscal> status, LocalDateTime antes);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NotaFiscalServico n where n.id = :id")
    Optional<NotaFiscalServico> travarPorId(Long id);

    /** Lista do admin: filtro por status, período do pagamento e busca por nome, CPF ou e-mail. */
    @Query(value = """
            select n from NotaFiscalServico n, Usuario u
             where u.id = n.usuarioId
               and n.status in :status
               and n.competencia >= :desde and n.competencia <= :ate
               and (:termo = '' or lower(u.nome) like lower(concat('%', :termo, '%'))
                    or lower(u.email) like lower(concat('%', :termo, '%'))
                    or n.tomadorCpf like concat('%', :termo, '%'))
             order by n.criadoEm desc, n.id desc
            """,
            countQuery = """
            select count(n) from NotaFiscalServico n, Usuario u
             where u.id = n.usuarioId
               and n.status in :status
               and n.competencia >= :desde and n.competencia <= :ate
               and (:termo = '' or lower(u.nome) like lower(concat('%', :termo, '%'))
                    or lower(u.email) like lower(concat('%', :termo, '%'))
                    or n.tomadorCpf like concat('%', :termo, '%'))
            """)
    Page<NotaFiscalServico> buscar(Collection<StatusNotaFiscal> status, java.time.LocalDate desde, java.time.LocalDate ate,
                                   String termo, Pageable pageable);

    @Query(value = "select nextval('seq_nfse_numero_dps')", nativeQuery = true)
    Long proximoNumeroDps();
}
