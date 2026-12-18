package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamentoSimulado;
import br.com.arenamatch.integracao.pagamento.GatewayPagamentoSimulado.EventoSimulado;
import br.com.arenamatch.repository.CobrancaRepository;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Simulador do Mercado Pago para desenvolvimento e homologação (dados mockados). Só existe com
 * arenamatch.pagamento.gateway=simulado; com o gateway real, todas as ações respondem 404.
 * Os eventos simulados entram na mesma fila dos webhooks e são processados na hora.
 */
@Service
public class SimuladorPagamentoService {

    private final ObjectProvider<GatewayPagamentoSimulado> simuladorProvider;
    private final CobrancaRepository cobrancaRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final ContratacaoAssinaturaService contratacaoService;
    private final EventoGatewayService eventoGatewayService;
    private final ExecutorOperacoesPendentes executor;
    private final PagamentoProperties properties;

    public SimuladorPagamentoService(ObjectProvider<GatewayPagamentoSimulado> simuladorProvider,
                                     CobrancaRepository cobrancaRepository, UsuarioAutenticadoService usuarioAutenticado,
                                     ContratacaoAssinaturaService contratacaoService,
                                     EventoGatewayService eventoGatewayService, ExecutorOperacoesPendentes executor,
                                     PagamentoProperties properties) {
        this.simuladorProvider = simuladorProvider;
        this.cobrancaRepository = cobrancaRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.contratacaoService = contratacaoService;
        this.eventoGatewayService = eventoGatewayService;
        this.executor = executor;
        this.properties = properties;
    }

    /** Dados da página "pagamento simulado" (valor e modalidade), só para o dono da referência. */
    public String descreverCheckout(String referencia) {
        exigirSimulador();
        Usuario u = usuarioAutenticado.exigirUsuario();
        Assinatura a = contratacaoService.localizarDoUsuario(referencia, u.getId());
        return a.getModalidade().name();
    }

    /** O comprador conclui o checkout simulado: APROVAR, RECUSAR ou PENDENTE. Devolve a URL de retorno. */
    public String concluirCheckout(String referencia, String acao) {
        GatewayPagamentoSimulado simulador = exigirSimulador();
        Usuario u = usuarioAutenticado.exigirUsuario();
        Assinatura a = contratacaoService.localizarDoUsuario(referencia, u.getId());
        String refGateway = a.isCartao() ? a.getReferencia().toString() : referenciaCobrancaAberta(a, referencia);
        GatewayPagamentoSimulado.Resultado resultado = switch (acao == null ? "" : acao) {
            case SimulacaoPagamentoDTO.APROVAR -> GatewayPagamentoSimulado.Resultado.APROVADO;
            case SimulacaoPagamentoDTO.RECUSAR -> GatewayPagamentoSimulado.Resultado.RECUSADO;
            case SimulacaoPagamentoDTO.PENDENTE -> GatewayPagamentoSimulado.Resultado.PENDENTE;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ação do simulador inválida.");
        };
        try {
            processar(simulador.simularCheckout(refGateway, resultado));
        } catch (GatewayPagamento.RecusouException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "O simulador não conhece este pagamento (o estado do simulador se perde ao reiniciar o app). Gere um novo link.");
        }
        return properties.getRetornoUrlEfetiva() + "?ref=" + a.getReferencia();
    }

    private void processar(List<EventoSimulado> eventos) {
        for (EventoSimulado e : eventos) {
            eventoGatewayService.registrarInterno(e.topico(), e.recursoId());
        }
        eventoGatewayService.processarPendentes();
        executor.executarLote();
        // Uma devolução pedida no processamento (duplicidade, arrependimento) também sai na hora.
        eventoGatewayService.processarPendentes();
    }

    private String referenciaCobrancaAberta(Assinatura a, String referenciaInformada) {
        return cobrancaRepository.findByReferencia(java.util.UUID.fromString(referenciaInformada))
                .filter(c -> c.getAssinaturaId().equals(a.getId()))
                .or(() -> cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA)
                        .stream().filter(c -> c.getCheckoutExterno() != null).reduce((x, y) -> y))
                .map(c -> c.getReferencia().toString())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Não há pagamento Pix em aberto."));
    }

    private GatewayPagamentoSimulado exigirSimulador() {
        GatewayPagamentoSimulado s = simuladorProvider.getIfAvailable();
        if (s == null || !properties.isGatewaySimulado()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return s;
    }
}
