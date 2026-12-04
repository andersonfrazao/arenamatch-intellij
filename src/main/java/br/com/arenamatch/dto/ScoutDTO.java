package br.com.arenamatch.dto;

import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.OrigemScout;
import br.com.arenamatch.enums.PeriodoScout;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.Data;

/**
 * Números privados do time no Meu Scout (ARENA-72), por modalidade, origem e período.
 * Geral (TOTAL) soma Arena Match e partidas externas; as outras abas mostram cada origem sozinha.
 */
@Data
public class ScoutDTO implements Serializable {
    private Long id;
    private String nome;
    private String escudo;
    private Modalidade modalidade;
    private OrigemScout origem;
    private PeriodoScout periodo;
    private int partidasJogadas;
    private int vitorias;
    private int empates;
    private int derrotas;
    private int golsPro;
    private int golsContra;
    /** Taxas do período: recebidas como mandante (+) menos as pagas como visitante (−). */
    private BigDecimal saldoTaxas = BigDecimal.ZERO;

    public int getSaldoGols() {
        return golsPro - golsContra;
    }
}
