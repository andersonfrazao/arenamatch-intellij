package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Adversário externo do time autenticado, com a situação do vínculo (ARENA-73). */
@Data
public class AdversarioVinculoDTO {
    public static final String LIVRE = "LIVRE";
    public static final String PENDENTE = "PENDENTE";
    public static final String VINCULADO = "VINCULADO";

    private Long id;
    private String nome;
    private long totalJogos;
    /** LIVRE, PENDENTE ou VINCULADO. */
    private String situacao;
    /** Código do convite; só enquanto o adversário não tem vínculo. */
    private String codigoConvite;
    private Long idPedidoPendente;
    private String nomeTimePedido;
    private String nomeTimeVinculado;
    private String escudoTimeVinculado;
    /** Outros adversários livres com nome parecido, sugeridos para o mesmo vínculo. */
    private List<Long> idsParecidos = new ArrayList<>();
    private long jogosConfirmados;
    private long jogosContestados;
    private long jogosDuplicados;
}
