package br.com.arenamatch.repository;

import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotaFiscalDocumentoRepository extends JpaRepository<NotaFiscalDocumento, Long> {
    Optional<NotaFiscalDocumento> findByNotaFiscalIdAndTipo(Long notaFiscalId, TipoDocumentoNotaFiscal tipo);

    /** Só os tipos existentes, sem carregar os arquivos (a lista da tela não lê BYTEA). */
    @Query("select d.notaFiscalId, d.tipo from NotaFiscalDocumento d where d.notaFiscalId in :ids")
    List<Object[]> buscarTipos(Collection<Long> ids);
}
