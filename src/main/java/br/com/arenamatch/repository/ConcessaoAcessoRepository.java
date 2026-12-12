package br.com.arenamatch.repository;

import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.enums.OrigemConcessao;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConcessaoAcessoRepository extends JpaRepository<ConcessaoAcesso, Long> {
    Optional<ConcessaoAcesso> findByChaveOrigem(String chaveOrigem);
    List<ConcessaoAcesso> findByUsuarioIdAndRevogadaEmIsNullOrderByInicioEmAsc(Long usuarioId);
    List<ConcessaoAcesso> findByUsuarioIdOrderByInicioEmDesc(Long usuarioId);
    List<ConcessaoAcesso> findByCobrancaIdAndRevogadaEmIsNull(Long cobrancaId);
    List<ConcessaoAcesso> findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(Long usuarioId, OrigemConcessao origem,
                                                                                LocalDateTime agora);
    Optional<ConcessaoAcesso> findFirstByUsuarioIdAndRevogadaEmIsNullOrderByFimEmDesc(Long usuarioId);
    List<ConcessaoAcesso> findByOrigemAndRevogadaEmIsNullAndFimEmLessThanEqual(OrigemConcessao origem, LocalDateTime agora);
}
