package br.com.arenamatch.enums;

/** Estado de um pagamento no Arena Match (o estado do gateway fica em estado_gateway). */
public enum EstadoPagamento {
    PENDENTE,
    APROVADO,
    RECUSADO,
    CANCELADO
}
