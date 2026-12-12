package br.com.arenamatch.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Tela "Pendências de pagamento" (ARENA-119): só o que precisa de atenção. */
@Data
public class PendenciasPagamentoDTO {
    private boolean vendaHabilitada;
    private String gateway;
    private String ambiente;
    private LocalDateTime eventoMaisAntigoSemProcessar;
    private long eventosPendentes;
    private List<Item> eventosComErro = new ArrayList<>();
    private List<Item> operacoesAtrasadas = new ArrayList<>();
    private List<Item> pedidosSemConclusao = new ArrayList<>();
    private List<Item> pagamentosDivergentes = new ArrayList<>();
    private List<Item> contestacoesAbertas = new ArrayList<>();
    private List<Item> assinaturasEmAtraso = new ArrayList<>();
    private long notasPendentesHaMaisDe24h;
    private long notasComErro;

    /** Linha genérica: o tipo diz qual ação o admin pode tomar (reprocessar evento, operação ou reconciliar). */
    @Data
    public static class Item {
        private String tipo;
        private Long id;
        private Long usuarioId;
        private String titulo;
        private String detalhe;
        private LocalDateTime desde;
        private Integer tentativas;
    }
}
