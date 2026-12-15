package br.com.arenamatch.repository;

import br.com.arenamatch.entity.PilotoVenda;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PilotoVendaRepository extends JpaRepository<PilotoVenda, Long> {
    boolean existsByUsuarioId(Long usuarioId);

    @Query("select count(p) > 0 from PilotoVenda p, Usuario u where u.id = p.usuarioId and lower(u.email) = lower(:email)")
    boolean existsByEmailDoUsuario(@Param("email") String email);

    List<PilotoVenda> findAllByOrderByIncluidoEmDesc();

    long deleteByUsuarioId(Long usuarioId);
}
