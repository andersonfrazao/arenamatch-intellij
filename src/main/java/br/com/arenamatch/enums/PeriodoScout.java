package br.com.arenamatch.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Período do Meu Scout (ARENA-72), contado a partir da data e hora de início de cada jogo. */
@Getter
@AllArgsConstructor
public enum PeriodoScout {
    TODO_PERIODO("Todo o período"),
    ULTIMOS_30_DIAS("Últimos 30 dias"),
    ULTIMOS_90_DIAS("Últimos 90 dias"),
    ULTIMOS_12_MESES("Últimos 12 meses");

    private final String descricao;
}
