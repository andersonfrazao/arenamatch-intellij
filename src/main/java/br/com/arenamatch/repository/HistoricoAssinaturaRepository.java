package br.com.arenamatch.repository;

import br.com.arenamatch.entity.HistoricoAssinatura;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HistoricoAssinaturaRepository extends JpaRepository<HistoricoAssinatura, Long> {
    List<HistoricoAssinatura> findTop100ByUsuarioIdOrderByRegistradoEmDescIdDesc(Long usuarioId);
}
