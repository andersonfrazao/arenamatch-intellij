package br.com.arenamatch.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Resposta do time vinculado a um jogo que o adversário registrou contra ele (ARENA-73). Só os confirmados
 * entram no Meu Scout dele; nenhum entra no ranking oficial.
 */
@Getter
@AllArgsConstructor
public enum SituacaoReconhecimento {
    CONFIRMADA("Confirmado"),
    CONTESTADA("Contestado"),
    /** O time vinculado também registrou o mesmo jogo: vale o registro dele, e este não conta de novo. */
    DUPLICADA("Já registrado por você");

    private final String descricao;
}
