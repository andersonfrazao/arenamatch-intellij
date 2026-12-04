package br.com.arenamatch.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Aba do Meu Scout (ARENA-72).
 * <ul>
 *   <li>{@link #TOTAL} ("Geral"): soma as partidas do Arena Match e as partidas externas, cada jogo uma vez.</li>
 *   <li>{@link #MATCH} ("Arena Match"): partidas combinadas pelo app, com placar confirmado pelos dois times,
 *       as mesmas do ranking oficial.</li>
 *   <li>{@link #MANUAL} ("Partidas externas"): jogos registrados pelo próprio time, com placar informado por ele.</li>
 * </ul>
 * A soma vale só para o scout privado do time; o ranking oficial continua só com as partidas do Arena Match.
 */
@Getter
@AllArgsConstructor
public enum OrigemScout {
    TOTAL("Geral"),
    MATCH("Arena Match"),
    MANUAL("Partidas externas");

    private final String descricao;

    public boolean incluiMatch() {
        return this != MANUAL;
    }

    public boolean incluiManual() {
        return this != MATCH;
    }
}
