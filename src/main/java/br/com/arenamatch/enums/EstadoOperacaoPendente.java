package br.com.arenamatch.enums;

/** Estado de uma operação do outbox. */
public enum EstadoOperacaoPendente {
    PENDENTE,
    EM_EXECUCAO,
    CONCLUIDA,
    ERRO_DEFINITIVO
}
