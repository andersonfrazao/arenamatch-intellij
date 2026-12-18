package br.com.arenamatch.enums;

/** Estado de um webhook recebido. */
public enum EstadoEventoGateway {
    PENDENTE,
    EM_EXECUCAO,
    PROCESSADO,
    IGNORADO,
    ERRO
}
