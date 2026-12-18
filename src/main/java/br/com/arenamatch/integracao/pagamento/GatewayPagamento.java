package br.com.arenamatch.integracao.pagamento;

import br.com.arenamatch.enums.AmbientePagamento;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Gateway de pagamento visto pelos Services (ARENA-113). Devolve records de domínio, nunca DTOs do
 * Mercado Pago, o que permite trocar a implementação real pelo simulador em desenvolvimento e nos testes.
 */
public interface GatewayPagamento {

    String STATUS_CONTRATO_PENDENTE = "pending";
    String STATUS_CONTRATO_AUTORIZADO = "authorized";
    String STATUS_CONTRATO_PAUSADO = "paused";
    String STATUS_CONTRATO_CANCELADO = "cancelled";

    String STATUS_FATURA_AGENDADA = "scheduled";
    String STATUS_FATURA_PROCESSADA = "processed";
    String STATUS_FATURA_RETENTATIVA = "recycling";
    String STATUS_FATURA_CANCELADA = "cancelled";

    String STATUS_PAGAMENTO_APROVADO = "approved";
    String STATUS_PAGAMENTO_PENDENTE = "pending";
    String STATUS_PAGAMENTO_EM_ANALISE = "in_process";
    String STATUS_PAGAMENTO_RECUSADO = "rejected";
    String STATUS_PAGAMENTO_CANCELADO = "cancelled";
    String STATUS_PAGAMENTO_DEVOLVIDO = "refunded";
    String STATUS_PAGAMENTO_CONTESTADO = "charged_back";
    String STATUS_PAGAMENTO_EM_MEDIACAO = "in_mediation";

    String TOPICO_PAGAMENTO = "payment";
    String TOPICO_CONTRATO = "subscription_preapproval";
    String TOPICO_FATURA = "subscription_authorized_payment";

    /** Contrato recorrente (preapproval). */
    record Contrato(String id, String referencia, String status, String checkoutUrl, BigDecimal valor,
                    LocalDateTime proximaCobranca) {
    }

    /** Fatura de um ciclo do contrato (authorized_payment). */
    record Fatura(String id, String contratoId, String status, String pagamentoId, String pagamentoStatus,
                  LocalDateTime dataCobranca, BigDecimal valor) {
    }

    /** Uma transação (payment). */
    record PagamentoExterno(String id, String referencia, String contratoId, String status, String statusDetalhe,
                            BigDecimal valor, BigDecimal valorPagoComprador, String moeda, String contaRecebedora,
                            boolean producao, String meio, Integer parcelas, LocalDateTime aprovadoEm,
                            LocalDateTime atualizadoEm, BigDecimal valorDevolvido) {
    }

    record Devolucao(String id, String pagamentoId, String status, BigDecimal valor, String chaveIdempotencia) {
    }

    record Checkout(String id, String url, LocalDateTime expiraEm) {
    }

    /**
     * Contrato novo. Com {@code tokenCartao} (ARENA-122), o contrato nasce autorizado com o cartão digitado no
     * formulário do Mercado Pago, sem redirecionar o cliente. O token é de uso único e fica fora do toString.
     */
    record NovoContrato(String referencia, String descricao, String emailPagador, BigDecimal valor, String moeda,
                        LocalDateTime inicioEm, String urlRetorno, String urlNotificacao, String tokenCartao) {
        @Override
        public String toString() {
            return "NovoContrato[referencia=" + referencia + ", valor=" + valor + ", inicioEm=" + inicioEm
                    + ", comCartao=" + (tokenCartao != null) + "]";
        }
    }

    record NovoPix(String referencia, String descricao, String emailPagador, BigDecimal valor, LocalDateTime expiraEm,
                   String urlNotificacao, String chaveIdempotencia) {
        @Override
        public String toString() {
            return "NovoPix[referencia=" + referencia + ", valor=" + valor + ", expiraEm=" + expiraEm + "]";
        }
    }

    /** Pix criado: id do pagamento, código copia e cola e imagem PNG do QR Code em base64 (pode faltar no simulado). */
    record PixGerado(String pagamentoId, String copiaECola, String qrCodeBase64, LocalDateTime expiraEm) {
        @Override
        public String toString() {
            return "PixGerado[pagamentoId=" + pagamentoId + ", expiraEm=" + expiraEm + "]";
        }
    }

    record NovoCheckout(String referencia, String descricao, BigDecimal valor, String moeda, boolean somentePix,
                        LocalDateTime expiraEm, String urlRetorno, String urlNotificacao) {
    }

    Contrato criarContratoRecorrente(NovoContrato novo);

    Optional<Contrato> buscarContrato(String contratoId);

    Optional<Contrato> buscarContratoPorReferencia(String referencia);

    void cancelarContrato(String contratoId);

    Optional<Fatura> buscarFatura(String faturaId);

    List<Fatura> buscarFaturasDoContrato(String contratoId);

    Optional<PagamentoExterno> buscarPagamento(String pagamentoId);

    List<PagamentoExterno> buscarPagamentosPorReferencia(String referencia);

    List<PagamentoExterno> buscarPagamentosAlterados(LocalDateTime desde);

    Checkout criarCheckoutAvulso(NovoCheckout novo);

    /**
     * Pix na nossa tela (ARENA-123): cria o pagamento Pix direto no gateway, que devolve o código copia e cola e
     * o QR Code. A referência é a da cobrança; a chave de idempotência muda a cada novo Pix da mesma cobrança.
     */
    PixGerado criarPix(NovoPix novo);

    Devolucao devolver(String pagamentoId, BigDecimal valor, String chaveIdempotencia);

    List<Devolucao> buscarDevolucoes(String pagamentoId);

    String contaRecebedora();

    AmbientePagamento ambiente();

    /** O gateway recusou a requisição (4xx): repetir igual não adianta. */
    class RecusouException extends RuntimeException {
        public RecusouException(String mensagem) {
            super(mensagem);
        }
    }

    /** Timeout, 5xx ou queda: pode tentar de novo, sempre consultando antes. */
    class IndisponivelException extends RuntimeException {
        public IndisponivelException(String mensagem, Throwable causa) {
            super(mensagem, causa);
        }
    }
}
