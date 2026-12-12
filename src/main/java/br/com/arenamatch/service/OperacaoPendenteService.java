package br.com.arenamatch.service;

import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.enums.EstadoOperacaoPendente;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.repository.OperacaoPendenteRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outbox (ARENA-112/113). enfileirar participa da transação de quem chama, então a intenção só existe se o ato
 * que a originou foi confirmado. O executor (ExecutorOperacoesPendentes) chama o mundo externo fora da transação.
 */
@Service
public class OperacaoPendenteService {

    /** Espera entre tentativas: 1, 5, 15 e 60 minutos, depois a cada 6 horas. */
    static final int[] ESPERA_MINUTOS = {1, 5, 15, 60};
    static final int ESPERA_LONGA_MINUTOS = 360;
    public static final int MAXIMO_TENTATIVAS = 10;
    private static final int MINUTOS_TRAVA = 5;

    private final OperacaoPendenteRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OperacaoPendenteService(OperacaoPendenteRepository repository, ObjectMapper objectMapper, Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Dados opcionais de uma operação. */
    public static final class Refs {
        Long usuarioId;
        Long assinaturaId;
        Long cobrancaId;
        Long pedidoId;
        Long ajusteId;
        Long notaFiscalId;
        final Map<String, Object> parametros = new LinkedHashMap<>();

        public static Refs de() {
            return new Refs();
        }

        public Refs usuario(Long id) { this.usuarioId = id; return this; }
        public Refs assinatura(Long id) { this.assinaturaId = id; return this; }
        public Refs cobranca(Long id) { this.cobrancaId = id; return this; }
        public Refs pedido(Long id) { this.pedidoId = id; return this; }
        public Refs ajuste(Long id) { this.ajusteId = id; return this; }
        public Refs notaFiscal(Long id) { this.notaFiscalId = id; return this; }
        public Refs param(String chave, Object valor) {
            if (valor != null) {
                parametros.put(chave, String.valueOf(valor));
            }
            return this;
        }
    }

    /** Devolve true se a operação é nova; false se a chave de negócio já existia. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean enfileirar(TipoOperacaoPendente tipo, String chaveNegocio, Refs refs) {
        String parametros = refs.parametros.isEmpty() ? null : json(refs.parametros);
        return repository.inserirSeNova(tipo.name(), refs.usuarioId, refs.assinaturaId, refs.cobrancaId, refs.pedidoId,
                refs.ajusteId, refs.notaFiscalId, chaveNegocio, parametros, LocalDateTime.now(clock)) > 0;
    }

    /** Trava um lote (transação curta): as operações ficam EM_EXECUCAO até o resultado ser gravado. */
    @Transactional
    public List<OperacaoPendente> reservarLote(int limite) {
        LocalDateTime agora = LocalDateTime.now(clock);
        repository.liberarTravadas(agora);
        List<OperacaoPendente> lote = repository.travarLote(agora, limite);
        for (OperacaoPendente op : lote) {
            op.setEstado(EstadoOperacaoPendente.EM_EXECUCAO);
            op.setBloqueadoAte(agora.plusMinutes(MINUTOS_TRAVA));
        }
        return lote;
    }

    @Transactional
    public void concluir(Long operacaoId) {
        repository.findById(operacaoId).ifPresent(op -> {
            op.setEstado(EstadoOperacaoPendente.CONCLUIDA);
            op.setConcluidaEm(LocalDateTime.now(clock));
            op.setBloqueadoAte(null);
            op.setUltimoErro(null);
        });
    }

    /** Registra a falha e agenda a próxima tentativa; definitiva quando não adianta repetir. */
    @Transactional
    public OperacaoPendente registrarFalha(Long operacaoId, String erro, boolean definitiva) {
        OperacaoPendente op = repository.findById(operacaoId).orElseThrow();
        int tentativas = op.getTentativas() + 1;
        op.setTentativas(tentativas);
        op.setUltimoErro(resumir(erro));
        op.setBloqueadoAte(null);
        if (definitiva || tentativas >= MAXIMO_TENTATIVAS) {
            op.setEstado(EstadoOperacaoPendente.ERRO_DEFINITIVO);
        } else {
            op.setEstado(EstadoOperacaoPendente.PENDENTE);
            op.setProximaExecucaoEm(LocalDateTime.now(clock).plusMinutes(esperaMinutos(tentativas)));
        }
        return op;
    }

    /** Admin "Reprocessar operação": volta para a fila agora. */
    @Transactional
    public OperacaoPendente reprocessar(Long operacaoId) {
        OperacaoPendente op = repository.findById(operacaoId).orElseThrow();
        if (op.getEstado() == EstadoOperacaoPendente.CONCLUIDA) {
            return op;
        }
        op.setEstado(EstadoOperacaoPendente.PENDENTE);
        op.setProximaExecucaoEm(LocalDateTime.now(clock));
        op.setBloqueadoAte(null);
        if (op.getTentativas() >= MAXIMO_TENTATIVAS) {
            op.setTentativas(MAXIMO_TENTATIVAS - 1);
        }
        return op;
    }

    public Map<String, String> parametros(OperacaoPendente op) {
        if (op.getParametros() == null || op.getParametros().isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(op.getParametros(), new TypeReference<Map<String, String>>() { });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    static int esperaMinutos(int tentativas) {
        return tentativas <= ESPERA_MINUTOS.length ? ESPERA_MINUTOS[tentativas - 1] : ESPERA_LONGA_MINUTOS;
    }

    private String json(Map<String, Object> mapa) {
        try {
            return objectMapper.writeValueAsString(mapa);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Parametros invalidos para o outbox", e);
        }
    }

    static String resumir(String texto) {
        if (texto == null) {
            return null;
        }
        return texto.length() > 500 ? texto.substring(0, 500) : texto;
    }
}
