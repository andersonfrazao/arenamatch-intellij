package br.com.arenamatch.dto;

import br.com.arenamatch.enums.OrigemVinculo;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Pedido de vínculo pendente (ARENA-73). */
@Data
public class PedidoVinculoDTO {
    private Long id;
    private OrigemVinculo origem;
    private String nomeTimeOrigem;
    private String escudoTimeOrigem;
    private String cidadeTimeOrigem;
    private String nomeTimeDestino;
    private String escudoTimeDestino;
    private String cidadeTimeDestino;
    /** Nomes que o time de origem usou para o adversário nos registros. */
    private List<String> nomesAdversario = new ArrayList<>();
    /** Jogos ativos registrados contra esses nomes. */
    private long totalJogos;
    private LocalDateTime criadaEm;
}
