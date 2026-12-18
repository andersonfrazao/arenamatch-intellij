package br.com.arenamatch.enums;

/** Comandos do outbox, executados fora da transação que os originou. */
public enum TipoOperacaoPendente {
    CANCELAR_PREAPPROVAL,
    DEVOLVER_PAGAMENTO,
    EXPIRAR_CHECKOUT,
    CONCILIAR_CRIACAO,
    ENVIAR_EMAIL,
    ALERTAR_ADMIN,
    EMITIR_NFSE,
    CONSULTAR_DPS,
    CANCELAR_NFSE,
    ENVIAR_EMAIL_NFSE
}
