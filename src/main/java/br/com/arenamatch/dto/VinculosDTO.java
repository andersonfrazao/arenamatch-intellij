package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Tela de vínculos do adversário externo (ARENA-73), na visão do time autenticado. */
@Data
public class VinculosDTO {
    private Long idTime;
    private String nomeTime;
    /** Pedidos que outros times fizeram para este time (ele aceita ou recusa). */
    private List<PedidoVinculoDTO> recebidos = new ArrayList<>();
    /** Pedidos que este time fez e ainda aguardam resposta. */
    private List<PedidoVinculoDTO> enviados = new ArrayList<>();
    /** Adversários externos deste time, com a situação do vínculo. */
    private List<AdversarioVinculoDTO> meusAdversarios = new ArrayList<>();
    /** Times que vincularam um adversário a este time. */
    private List<VinculoAtivoDTO> vinculadosAMim = new ArrayList<>();
    /** Jogos que esses times registraram contra este time, para confirmar, contestar ou marcar como duplicado. */
    private List<JogoVinculadoDTO> jogos = new ArrayList<>();
}
