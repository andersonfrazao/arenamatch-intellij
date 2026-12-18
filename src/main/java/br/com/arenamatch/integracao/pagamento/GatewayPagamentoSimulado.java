package br.com.arenamatch.integracao.pagamento;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.enums.AmbientePagamento;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Mercado Pago simulado (padrão até a homologação real, ARENA-111). Guarda o estado em memória e oferece
 * operações de simulação (aprovar, recusar, renovar, estornar...) que geram os mesmos tópicos de webhook do
 * gateway real. O checkout é a página pagamento-simulado.xhtml do próprio app.
 * O estado se perde ao reiniciar: serve para desenvolvimento e homologação, nunca para produção.
 */
@Component
@ConditionalOnProperty(name = "arenamatch.pagamento.gateway", havingValue = PagamentoProperties.GATEWAY_SIMULADO, matchIfMissing = true)
public class GatewayPagamentoSimulado implements GatewayPagamento {

    public static final String CONTA_SIMULADA = "SIMULADA-0001";
    /** Tokens do formulário de cartão de teste (ARENA-122): qualquer outro valor é recusado. */
    public static final String TOKEN_CARTAO_APROVADO = "SIM-CARTAO-APROVADO";
    public static final String TOKEN_CARTAO_RECUSADO = "SIM-CARTAO-RECUSADO";

    /** Evento que o simulador "enviaria" por webhook. */
    public record EventoSimulado(String topico, String recursoId) {
    }

    public enum Resultado { APROVADO, RECUSADO, PENDENTE }

    private final Clock clock;
    /** Começa no relógio para os ids não se repetirem depois de reiniciar a aplicação com o mesmo banco. */
    private final AtomicLong sequencia;
    private final Map<String, Contrato> contratos = new ConcurrentHashMap<>();
    private final Map<String, NovoCheckout> checkouts = new ConcurrentHashMap<>();
    private final Map<String, Fatura> faturas = new ConcurrentHashMap<>();
    private final Map<String, PagamentoExterno> pagamentos = new ConcurrentHashMap<>();
    private final Map<String, Devolucao> devolucoes = new ConcurrentHashMap<>();
    /** Falhas forçadas pelo teste/admin: a próxima chamada a cancelar ou devolver falha. */
    private volatile boolean indisponivel;

    public GatewayPagamentoSimulado(Clock clock) {
        this.clock = clock;
        this.sequencia = new AtomicLong(clock.millis());
    }

    // ------------------------------------------------------------------ contrato da interface

    @Override
    public Contrato criarContratoRecorrente(NovoContrato novo) {
        verificarDisponivel();
        if (novo.emailPagador() == null || !novo.emailPagador().contains("@")) {
            throw new RecusouException("payer_email invalido");
        }
        String id = "SIM-PRE-" + sequencia.incrementAndGet();
        if (novo.tokenCartao() != null) {
            // ARENA-122: cartão digitado na tela. Como no Mercado Pago, a recusa volta na hora e a aprovação já nasce
            // autorizada, cobrando a 1ª mensalidade (ou só em inicioEm, na reativação).
            if (!TOKEN_CARTAO_APROVADO.equals(novo.tokenCartao())) {
                throw new RecusouException("CC_VAL_433 (cartao de teste recusado)");
            }
            Contrato contrato = new Contrato(id, novo.referencia(), STATUS_CONTRATO_AUTORIZADO, null, novo.valor(),
                    novo.inicioEm());
            contratos.put(id, contrato);
            if (novo.inicioEm() == null || !novo.inicioEm().isAfter(agora())) {
                cobrarCiclo(contrato, Resultado.APROVADO, novo.referencia());
            }
            return contrato;
        }
        Contrato contrato = new Contrato(id, novo.referencia(), STATUS_CONTRATO_PENDENTE,
                "pagamento-simulado.xhtml?ref=" + novo.referencia(), novo.valor(), novo.inicioEm());
        contratos.put(id, contrato);
        return contrato;
    }

    @Override
    public Optional<Contrato> buscarContrato(String contratoId) {
        return Optional.ofNullable(contratos.get(contratoId));
    }

    @Override
    public Optional<Contrato> buscarContratoPorReferencia(String referencia) {
        return contratos.values().stream().filter(c -> c.referencia().equals(referencia)).findFirst();
    }

    @Override
    public void cancelarContrato(String contratoId) {
        verificarDisponivel();
        Contrato c = contratos.get(contratoId);
        if (c == null) {
            throw new RecusouException("preapproval inexistente");
        }
        contratos.put(contratoId, comStatus(c, STATUS_CONTRATO_CANCELADO));
    }

    @Override
    public Optional<Fatura> buscarFatura(String faturaId) {
        return Optional.ofNullable(faturas.get(faturaId));
    }

    @Override
    public List<Fatura> buscarFaturasDoContrato(String contratoId) {
        return faturas.values().stream().filter(f -> f.contratoId().equals(contratoId))
                .sorted(Comparator.comparing(Fatura::id)).toList();
    }

    @Override
    public Optional<PagamentoExterno> buscarPagamento(String pagamentoId) {
        return Optional.ofNullable(pagamentos.get(pagamentoId));
    }

    @Override
    public List<PagamentoExterno> buscarPagamentosPorReferencia(String referencia) {
        return pagamentos.values().stream().filter(p -> referencia.equals(p.referencia())).toList();
    }

    @Override
    public List<PagamentoExterno> buscarPagamentosAlterados(LocalDateTime desde) {
        return pagamentos.values().stream()
                .filter(p -> p.atualizadoEm() != null && !p.atualizadoEm().isBefore(desde)).toList();
    }

    @Override
    public Checkout criarCheckoutAvulso(NovoCheckout novo) {
        verificarDisponivel();
        String id = "SIM-PREF-" + sequencia.incrementAndGet();
        checkouts.put(novo.referencia(), novo);
        return new Checkout(id, "pagamento-simulado.xhtml?ref=" + novo.referencia(), novo.expiraEm());
    }

    @Override
    public PixGerado criarPix(NovoPix novo) {
        verificarDisponivel();
        // Fica como um checkout avulso: o pagamento sai de simularCheckout (página do simulador ou admin).
        checkouts.put(novo.referencia(), new NovoCheckout(novo.referencia(), novo.descricao(), novo.valor(), "BRL", true,
                novo.expiraEm(), null, novo.urlNotificacao()));
        String id = "SIM-PIX-" + sequencia.incrementAndGet();
        return new PixGerado(id, "00020126580014BR.GOV.BCB.PIX0136SIMULADO-ARENA-MATCH-" + id + "5204000053039865802BR6304ABCD",
                null, novo.expiraEm());
    }

    @Override
    public Devolucao devolver(String pagamentoId, BigDecimal valor, String chaveIdempotencia) {
        verificarDisponivel();
        Optional<Devolucao> repetida = devolucoes.values().stream()
                .filter(d -> chaveIdempotencia.equals(d.chaveIdempotencia())).findFirst();
        if (repetida.isPresent()) {
            return repetida.get();
        }
        PagamentoExterno p = pagamentos.get(pagamentoId);
        if (p == null) {
            throw new RecusouException("payment inexistente");
        }
        BigDecimal jaDevolvido = p.valorDevolvido() == null ? BigDecimal.ZERO : p.valorDevolvido();
        if (jaDevolvido.add(valor).compareTo(p.valor()) > 0) {
            throw new RecusouException("valor acima do disponivel para devolucao");
        }
        Devolucao devolucao = new Devolucao("SIM-REF-" + sequencia.incrementAndGet(), pagamentoId, "approved", valor,
                chaveIdempotencia);
        devolucoes.put(devolucao.id(), devolucao);
        BigDecimal total = jaDevolvido.add(valor);
        pagamentos.put(pagamentoId, comStatus(p, total.compareTo(p.valor()) >= 0 ? STATUS_PAGAMENTO_DEVOLVIDO : p.status(),
                total));
        return devolucao;
    }

    @Override
    public List<Devolucao> buscarDevolucoes(String pagamentoId) {
        return devolucoes.values().stream().filter(d -> d.pagamentoId().equals(pagamentoId)).toList();
    }

    @Override
    public String contaRecebedora() {
        return CONTA_SIMULADA;
    }

    @Override
    public AmbientePagamento ambiente() {
        return AmbientePagamento.TESTE;
    }

    // ------------------------------------------------------------------ operações de simulação

    public boolean conheceReferencia(String referencia) {
        return checkouts.containsKey(referencia) || buscarContratoPorReferencia(referencia).isPresent();
    }

    /** O comprador concluiu (ou não) o checkout de uma contratação ou de um Pix. */
    public List<EventoSimulado> simularCheckout(String referencia, Resultado resultado) {
        List<EventoSimulado> eventos = new ArrayList<>();
        Optional<Contrato> contrato = buscarContratoPorReferencia(referencia);
        if (contrato.isPresent()) {
            Contrato c = contrato.get();
            if (resultado == Resultado.APROVADO && !STATUS_CONTRATO_AUTORIZADO.equals(c.status())) {
                contratos.put(c.id(), comStatus(c, STATUS_CONTRATO_AUTORIZADO));
                eventos.add(new EventoSimulado(TOPICO_CONTRATO, c.id()));
            }
            // Reativação com início futuro: autoriza sem cobrar agora.
            boolean cobrancaFutura = c.proximaCobranca() != null && c.proximaCobranca().isAfter(agora());
            if (!cobrancaFutura) {
                eventos.addAll(cobrarCiclo(c, resultado, referencia));
            }
            return eventos;
        }
        NovoCheckout checkout = checkouts.get(referencia);
        if (checkout == null) {
            throw new RecusouException("referencia desconhecida no simulador");
        }
        PagamentoExterno p = novoPagamento(referencia, null, checkout.valor(), resultado, "bank_transfer");
        eventos.add(new EventoSimulado(TOPICO_PAGAMENTO, p.id()));
        return eventos;
    }

    /** Cobrança do próximo ciclo de um contrato recorrente (renovação). */
    public List<EventoSimulado> simularRenovacao(String contratoId, boolean aprovada) {
        Contrato c = contratos.get(contratoId);
        if (c == null) {
            throw new RecusouException("preapproval inexistente");
        }
        if (STATUS_CONTRATO_CANCELADO.equals(c.status())) {
            throw new RecusouException("preapproval cancelado nao gera cobranca");
        }
        return cobrarCiclo(c, aprovada ? Resultado.APROVADO : Resultado.RECUSADO, c.referencia());
    }

    public List<EventoSimulado> simularEstornoExterno(String pagamentoId) {
        PagamentoExterno p = exigirPagamento(pagamentoId);
        pagamentos.put(pagamentoId, comStatus(p, STATUS_PAGAMENTO_DEVOLVIDO, p.valor()));
        return List.of(new EventoSimulado(TOPICO_PAGAMENTO, pagamentoId));
    }

    public List<EventoSimulado> simularContestacao(String pagamentoId) {
        PagamentoExterno p = exigirPagamento(pagamentoId);
        pagamentos.put(pagamentoId, comStatus(p, STATUS_PAGAMENTO_CONTESTADO, p.valorDevolvido()));
        return List.of(new EventoSimulado(TOPICO_PAGAMENTO, pagamentoId));
    }

    public List<EventoSimulado> simularCancelamentoNaConta(String contratoId) {
        Contrato c = contratos.get(contratoId);
        if (c == null) {
            throw new RecusouException("preapproval inexistente");
        }
        contratos.put(contratoId, comStatus(c, STATUS_CONTRATO_CANCELADO));
        return List.of(new EventoSimulado(TOPICO_CONTRATO, contratoId));
    }

    public void setIndisponivel(boolean indisponivel) {
        this.indisponivel = indisponivel;
    }

    public boolean isIndisponivel() {
        return indisponivel;
    }

    // ------------------------------------------------------------------ apoio

    private List<EventoSimulado> cobrarCiclo(Contrato c, Resultado resultado, String referencia) {
        PagamentoExterno p = novoPagamento(referencia, c.id(), c.valor(), resultado, "credit_card");
        String statusFatura = switch (resultado) {
            case APROVADO -> STATUS_FATURA_PROCESSADA;
            case RECUSADO -> STATUS_FATURA_RETENTATIVA;
            case PENDENTE -> STATUS_FATURA_AGENDADA;
        };
        Fatura fatura = new Fatura("SIM-AUT-" + sequencia.incrementAndGet(), c.id(), statusFatura, p.id(), p.status(),
                agora(), c.valor());
        faturas.put(fatura.id(), fatura);
        return List.of(new EventoSimulado(TOPICO_FATURA, fatura.id()));
    }

    private PagamentoExterno novoPagamento(String referencia, String contratoId, BigDecimal valor, Resultado resultado,
                                           String meio) {
        String status = switch (resultado) {
            case APROVADO -> STATUS_PAGAMENTO_APROVADO;
            case RECUSADO -> STATUS_PAGAMENTO_RECUSADO;
            case PENDENTE -> STATUS_PAGAMENTO_EM_ANALISE;
        };
        LocalDateTime agora = agora();
        PagamentoExterno p = new PagamentoExterno("SIM-PAY-" + sequencia.incrementAndGet(), referencia, contratoId, status,
                resultado == Resultado.RECUSADO ? "cc_rejected_other_reason" : "accredited", valor, valor, "BRL",
                CONTA_SIMULADA, false, meio, 1, resultado == Resultado.APROVADO ? agora : null, agora, BigDecimal.ZERO);
        pagamentos.put(p.id(), p);
        return p;
    }

    private PagamentoExterno exigirPagamento(String pagamentoId) {
        PagamentoExterno p = pagamentos.get(pagamentoId);
        if (p == null) {
            throw new RecusouException("payment inexistente no simulador (o estado se perde ao reiniciar o app)");
        }
        return p;
    }

    private Contrato comStatus(Contrato c, String status) {
        return new Contrato(c.id(), c.referencia(), status, c.checkoutUrl(), c.valor(), c.proximaCobranca());
    }

    private PagamentoExterno comStatus(PagamentoExterno p, String status, BigDecimal devolvido) {
        return new PagamentoExterno(p.id(), p.referencia(), p.contratoId(), status, p.statusDetalhe(), p.valor(),
                p.valorPagoComprador(), p.moeda(), p.contaRecebedora(), p.producao(), p.meio(), p.parcelas(),
                p.aprovadoEm(), agora(), devolvido);
    }

    private void verificarDisponivel() {
        if (indisponivel) {
            throw new IndisponivelException("gateway simulado indisponivel", null);
        }
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }

    /** Referência aleatória para testes. */
    public static String novaReferencia() {
        return UUID.randomUUID().toString();
    }
}
