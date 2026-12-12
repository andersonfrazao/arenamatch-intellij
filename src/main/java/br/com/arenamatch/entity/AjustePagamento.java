package br.com.arenamatch.entity;

import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.TipoAjustePagamento;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Devolução, estorno ou contestação de um pagamento (ARENA-113/114). */
@Entity
@Table(name = "ajuste_pagamento")
@Getter
@Setter
public class AjustePagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_ajuste_pagamento_gen")
    @SequenceGenerator(name = "seq_ajuste_pagamento_gen", sequenceName = "seq_ajuste_pagamento", allocationSize = 1)
    private Long id;

    @Column(name = "pagamento_id", nullable = false)
    private Long pagamentoId;

    @Column(name = "pedido_id")
    private Long pedidoId;

    /** Enviada ao gateway como X-Idempotency-Key. */
    @Column(name = "chave_operacao", nullable = false, unique = true)
    private UUID chaveOperacao;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TipoAjustePagamento tipo;

    @Column(name = "ajuste_externo", length = 60)
    private String ajusteExterno;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoAjustePagamento estado;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(length = 200)
    private String motivo;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    @Column(name = "liquidado_em")
    private LocalDateTime liquidadoEm;

    @PreUpdate
    void aoAtualizar() {
        atualizadoEm = LocalDateTime.now();
    }
}
