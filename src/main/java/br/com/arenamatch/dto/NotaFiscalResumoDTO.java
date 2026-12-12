package br.com.arenamatch.dto;

import br.com.arenamatch.enums.OrigemNotaFiscal;
import br.com.arenamatch.enums.StatusNotaFiscal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** Linha de nota fiscal: lista do admin e "Minha assinatura" (ARENA-110). CPF sempre mascarado. */
@Data
public class NotaFiscalResumoDTO {
    private Long id;
    private Long usuarioId;
    private String clienteNome;
    private String clienteEmail;
    private String cpfMascarado;
    private String plano;
    private BigDecimal valor;
    private LocalDateTime pagamentoEm;
    private LocalDate competencia;
    private LocalDateTime periodoInicio;
    private LocalDateTime periodoFim;
    private StatusNotaFiscal status;
    private String numeroNfse;
    private String chaveAcesso;
    private OrigemNotaFiscal origemEmissao;
    private OrigemNotaFiscal origemCancelamento;
    private LocalDateTime emitidaEm;
    private LocalDateTime canceladaEm;
    private Long diasDesdeEmissao;
    private String ultimoErro;
    private LocalDateTime ultimoEnvioEm;
    private Boolean ultimoEnvioSucesso;
    private boolean temPdf;
    private boolean temXml;
    private boolean temXmlCancelamento;
}
