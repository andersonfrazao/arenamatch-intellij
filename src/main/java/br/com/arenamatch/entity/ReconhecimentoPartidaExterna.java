package br.com.arenamatch.entity;

import br.com.arenamatch.enums.SituacaoReconhecimento;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * Resposta do time vinculado a um jogo registrado pelo adversário (ARENA-73). Sem registro, o jogo está
 * aguardando revisão. Corrigir o placar apaga a resposta, para que o time vinculado revise de novo.
 */
@Entity
@Table(name = "reconhecimento_partida_externa")
@Getter
@Setter
public class ReconhecimentoPartidaExterna {
    @Id
    @Column(name = "id_partida_externa")
    private Long idPartidaExterna;

    @Column(name = "id_time", nullable = false)
    private Long idTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SituacaoReconhecimento situacao;

    @Column(length = 300)
    private String motivo;

    /** Registro do próprio time vinculado que representa o mesmo jogo (só em DUPLICADA). */
    @Column(name = "id_partida_duplicada")
    private Long idPartidaDuplicada;

    @Column(name = "respondido_em", nullable = false)
    private LocalDateTime respondidoEm;
}
