package br.com.arenamatch.entity;

import br.com.arenamatch.enums.DivergenciaPagamento;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.MeioPagamento;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Uma transação do gateway (ARENA-113). Só APROVADO e sem divergência concede acesso. */
@Entity
@Table(name = "pagamento")
@Getter
@Setter
public class Pagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_pagamento_gen")
    @SequenceGenerator(name = "seq_pagamento_gen", sequenceName = "seq_pagamento", allocationSize = 1)
    private Long id;

    @Column(name = "cobranca_id", nullable = false)
    private Long cobrancaId;

    @Column(name = "pagamento_externo", nullable = false, unique = true, length = 60)
    private String pagamentoExterno;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MeioPagamento meio;

    private Short parcelas;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(name = "valor_pago_comprador", precision = 12, scale = 2)
    private BigDecimal valorPagoComprador;

    @Column(length = 3)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String moeda;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoPagamento estado;

    @Column(name = "estado_gateway", length = 30)
    private String estadoGateway;

    @Column(name = "detalhe_gateway", length = 60)
    private String detalheGateway;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private DivergenciaPagamento divergencia;

    @Column(name = "aprovado_em")
    private LocalDateTime aprovadoEm;

    @Column(name = "atualizado_gateway_em")
    private LocalDateTime atualizadoGatewayEm;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    @PreUpdate
    void aoAtualizar() {
        atualizadoEm = LocalDateTime.now();
    }
}
