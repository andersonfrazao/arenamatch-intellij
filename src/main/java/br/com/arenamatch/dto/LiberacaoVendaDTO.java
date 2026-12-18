package br.com.arenamatch.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Situação da venda do PRO e contas piloto, para Admin > Assinaturas > Venda (ARENA-119). */
@Data
public class LiberacaoVendaDTO {
    private boolean vendaHabilitada;
    private String gateway;
    private String ambiente;
    private boolean gatewayPronto;
    /** Por que a venda não pode ser aberta agora (gateway não pronto); null quando pode. */
    private String motivoGatewayNaoPronto;
    private List<Piloto> pilotos = new ArrayList<>();

    @Data
    public static class Piloto {
        private Long usuarioId;
        private String nome;
        private String email;
        private String time;
        private LocalDateTime incluidoEm;
        private String incluidoPor;
        private String observacao;
    }
}
