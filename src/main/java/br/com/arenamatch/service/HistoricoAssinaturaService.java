package br.com.arenamatch.service;

import br.com.arenamatch.entity.HistoricoAssinatura;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.repository.HistoricoAssinaturaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

/** Trilha só de inserção da assinatura e da nota fiscal (ARENA-112). */
@Service
public class HistoricoAssinaturaService {

    private final HistoricoAssinaturaRepository repository;
    private final Clock clock;

    public HistoricoAssinaturaService(HistoricoAssinaturaRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public HistoricoAssinatura registrar(Long usuarioId, AcaoHistoricoAssinatura acao, OrigemHistorico origem,
                                         Consumer<HistoricoAssinatura> detalhes) {
        HistoricoAssinatura h = new HistoricoAssinatura();
        h.setUsuarioId(usuarioId);
        h.setAcao(acao);
        h.setOrigem(origem);
        h.setRegistradoEm(LocalDateTime.now(clock));
        if (detalhes != null) {
            detalhes.accept(h);
        }
        if (h.getMotivo() != null && h.getMotivo().length() > 500) {
            h.setMotivo(h.getMotivo().substring(0, 500));
        }
        return repository.save(h);
    }
}
