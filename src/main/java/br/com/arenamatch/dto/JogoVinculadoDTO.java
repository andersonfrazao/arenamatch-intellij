package br.com.arenamatch.dto;

import br.com.arenamatch.enums.Categoria;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.SituacaoReconhecimento;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Jogo registrado por outro time contra o time autenticado, na visão deste (ARENA-73). */
@Data
public class JogoVinculadoDTO {
    private Long idPartidaExterna;
    private String nomeTimeOrigem;
    private String escudoTimeOrigem;
    /** Nome que o outro time usou para este time no registro. */
    private String nomeRegistrado;
    private Modalidade modalidade;
    private Categoria categoria;
    private LocalDateTime dataHora;
    /** Mando deste time (o oposto do registro). */
    private MandoPartida mando;
    private Integer golsMeuTime;
    private Integer golsAdversario;
    private String nomeCampo;
    /** Resposta deste time; vazio enquanto não revisou. */
    private SituacaoReconhecimento situacao;
    private String motivo;
    /** Registros deste time no mesmo dia e modalidade, que podem ser o mesmo jogo. */
    private List<DuplicidadeVinculoDTO> possiveisDuplicados = new ArrayList<>();
}
