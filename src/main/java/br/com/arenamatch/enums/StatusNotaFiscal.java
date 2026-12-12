package br.com.arenamatch.enums;

/** Situação de uma NFS-e (ARENA-110). */
public enum StatusNotaFiscal {
    AGUARDANDO_EMISSAO,
    PROCESSANDO,
    EMITIDA,
    ERRO_EMISSAO,
    DISPENSADA,
    AGUARDANDO_CANCELAMENTO,
    CANCELANDO,
    CANCELADA,
    ERRO_CANCELAMENTO
}
