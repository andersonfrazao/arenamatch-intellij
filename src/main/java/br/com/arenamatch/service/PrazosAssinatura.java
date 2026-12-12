package br.com.arenamatch.service;

import java.time.LocalDateTime;

/**
 * Regras de data da cobrança (ARENA-112/115), puras para teste com relógio fixo.
 * Intervalos são sempre [inicio, fim). Tolerância e arrependimento vão até o fim do último dia (23:59:59).
 */
public final class PrazosAssinatura {

    private PrazosAssinatura() {
    }

    /** Ciclo n (1, 2, ...) do cartão, sempre calculado a partir da âncora: 31/01 → 28 ou 29/02 → 31/03. */
    public static LocalDateTime inicioCiclo(LocalDateTime ancora, int ciclo) {
        return ancora.plusMonths(ciclo - 1L);
    }

    public static LocalDateTime fimCiclo(LocalDateTime ancora, int ciclo) {
        return ancora.plusMonths(ciclo);
    }

    /** Número do ciclo que começa exatamente em (ou que contém) o instante informado. */
    public static int cicloEm(LocalDateTime ancora, LocalDateTime instante) {
        int ciclo = 1;
        while (!fimCiclo(ancora, ciclo).isAfter(instante)) {
            ciclo++;
        }
        return ciclo;
    }

    /** Fim exclusivo da tolerância: meia-noite depois do último dia (vencimento + dias). */
    public static LocalDateTime fimTolerancia(LocalDateTime vencimento, int dias) {
        return vencimento.toLocalDate().plusDays(dias + 1L).atStartOfDay();
    }

    /** Fim exclusivo do prazo de arrependimento contado da aprovação do pagamento. */
    public static LocalDateTime fimArrependimento(LocalDateTime aprovadoEm, int dias) {
        return aprovadoEm.toLocalDate().plusDays(dias + 1L).atStartOfDay();
    }

    public static LocalDateTime maior(LocalDateTime a, LocalDateTime b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isAfter(b) ? a : b;
    }
}
