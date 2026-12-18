package br.com.arenamatch.dto;

import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * Pix na nossa tela (ARENA-123): o código copia e cola e o QR Code do Pix de uma cobrança, com a situação do
 * pagamento. A situação usa os valores de {@link SituacaoCheckoutDTO}.
 */
@Data
public class PixDTO {
    private String referencia;
    private BigDecimal valor;
    private LocalDateTime expiraEm;
    private String copiaECola;
    /** Imagem PNG do QR Code em base64; vazia no gateway simulado. */
    private String qrCodeBase64;
    private String situacao;
    private boolean simulador;
    private LocalDateTime acessoAte;
    private PlanoAssinatura planoAssinatura;
    private StatusPagamento statusPagamento;
}
