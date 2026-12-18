package br.com.arenamatch.repository;

import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.PlanoAssinatura;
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
import org.springframework.stereotype.Repository;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByEmail(String email);
    Optional<Usuario> findByCpf(String cpf);
    Optional<Usuario> findByTokenDesafioAdmin(String tokenDesafioAdmin);

    @Query("""
            select u
              from Usuario u
             where lower(u.nome) like lower(concat('%', :termo, '%'))
                or lower(u.email) like lower(concat('%', :termo, '%'))
             order by u.nome
            """)
    Page<Usuario> buscarPorNomeOuEmail(String termo, Pageable pageable);

    /**
     * ARENA-112: ponto único de serialização da cobrança. Todo processamento que altera assinatura,
     * cobrança ou concessão trava a linha do usuário antes (SELECT ... FOR UPDATE).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id = :id")
    Optional<Usuario> travarPorId(Long id);

    /** Projeções vencidas: o job de vigência recalcula (substitui a conversão de trials expirados). */
    @Query("""
            select u.id
              from Usuario u
             where u.dataExpiracao is not null
               and u.dataExpiracao <= :agora
               and (u.planoAssinatura is null or u.planoAssinatura <> br.com.arenamatch.enums.PlanoAssinatura.BASICO)
            """)
    List<Long> buscarIdsComProjecaoVencida(LocalDateTime agora);

    @Query("select u.id from Usuario u where u.planoAssinatura in :planos order by u.id")
    List<Long> buscarIdsPorPlano(Collection<PlanoAssinatura> planos);
}
