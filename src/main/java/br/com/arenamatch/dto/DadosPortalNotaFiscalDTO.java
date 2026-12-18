package br.com.arenamatch.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

/** "Dados para o portal": tudo o que é preciso para emitir a nota à mão no Emissor Nacional (ARENA-110). */
@Data
public class DadosPortalNotaFiscalDTO {
    private Long notaId;
    private String tomadorCpf;
    private String tomadorNome;
    private BigDecimal valor;
    private LocalDate competencia;
    private String descricao;
    private String codigoTributacaoNacional;
    private String codigoTributacaoMunicipal;
    private String codigoNbs;
    private String cnpjPrestador;
    private String motivoCancelamento;
}
