package br.com.arenamatch.dto;

import lombok.Data;

/** Ações do simulador do Mercado Pago (somente com o gateway simulado). */
@Data
public class SimulacaoPagamentoDTO {
    public static final String APROVAR = "APROVAR";
    public static final String RECUSAR = "RECUSAR";
    public static final String PENDENTE = "PENDENTE";
    public static final String RENOVACAO_APROVADA = "RENOVACAO_APROVADA";
    public static final String RENOVACAO_RECUSADA = "RENOVACAO_RECUSADA";
    public static final String ESTORNO = "ESTORNO";
    public static final String CONTESTACAO = "CONTESTACAO";
    public static final String CANCELAR_NA_CONTA = "CANCELAR_NA_CONTA";

    private String acao;
    private Long assinaturaId;
    private Long pagamentoId;
}
