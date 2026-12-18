package br.com.arenamatch.dto;

import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** Tela "Minha assinatura" (ARENA-114): estado efetivo e as ações possíveis, decididas no backend. */
@Data
public class MinhaAssinaturaDTO {
    private PlanoAssinatura planoAssinatura;
    private StatusPagamento statusPagamento;
    private LocalDateTime acessoAte;
    /** TESTE, PAGAMENTO, TOLERANCIA ou NENHUM. */
    private String origemAcesso;

    private Long assinaturaId;
    private EstadoAssinatura estado;
    private ModalidadeAssinatura modalidade;
    private LocalDateTime inicioEm;
    private LocalDateTime pagoAte;
    private LocalDateTime proximaCobrancaEm;
    private BigDecimal valorMensal;
    private LocalDateTime toleranciaAte;

    private boolean vendaDisponivel;
    private boolean cpfCadastrado;
    private String emailSugerido;
    private String versaoTermos;

    private boolean podeAssinar;
    private boolean podeRetomarCheckout;
    private String checkoutPendenteUrl;
    private boolean podeCancelar;
    private boolean podeArrepender;
    private boolean podeReativar;
    private boolean podePagarProximoPeriodo;

    private LocalDateTime prazoArrependimento;
    private BigDecimal valorArrependimento;
    private String protocoloCancelamento;
    private boolean cancelamentoEmProcessamento;
    private String protocoloArrependimento;
    private boolean devolucaoEmProcessamento;
    private boolean simulador;
    /** Chave pública do formulário de cartão do Mercado Pago (ARENA-122); vazia no simulador. Não é segredo. */
    private String chavePublicaCartao;
}
