package br.com.arenamatch.enums;

import java.util.EnumSet;
import java.util.Set;

/** Estados de uma assinatura (ARENA-112). */
public enum EstadoAssinatura {
    PENDENTE,
    ATIVA,
    EM_ATRASO,
    CANCELAMENTO_AGENDADO,
    ENCERRADA,
    EXPIRADA,
    DESFEITA;

    /** Os estados cobertos pelo índice único uq_assinatura_vigente. */
    public static final Set<EstadoAssinatura> VIGENTES = EnumSet.of(ATIVA, EM_ATRASO, CANCELAMENTO_AGENDADO);

    public boolean isVigente() {
        return VIGENTES.contains(this);
    }
}
