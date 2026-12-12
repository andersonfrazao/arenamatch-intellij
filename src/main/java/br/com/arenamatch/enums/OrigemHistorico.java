package br.com.arenamatch.enums;

/** Quem provocou uma linha do histórico da assinatura. */
public enum OrigemHistorico {
    WEBHOOK,
    RECONCILIACAO,
    USUARIO,
    ADMIN,
    JOB,
    MIGRACAO
}
