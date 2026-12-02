package br.com.arenamatch.dto;

import br.com.arenamatch.enums.SituacaoReconhecimento;
import lombok.Data;

/** Resposta do time vinculado a um jogo (ARENA-73). DUPLICADA exige o registro próprio equivalente. */
@Data
public class ReconhecimentoJogoDTO {
    private SituacaoReconhecimento situacao;
    private String motivo;
    private Long idPartidaDuplicada;
}
