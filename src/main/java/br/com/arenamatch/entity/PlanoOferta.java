package br.com.arenamatch.entity;

import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Preço versionado de um plano (ARENA-112). */
@Entity
@Table(name = "plano_oferta")
@Getter
@Setter
public class PlanoOferta {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_plano_oferta_gen")
    @SequenceGenerator(name = "seq_plano_oferta_gen", sequenceName = "seq_plano_oferta", allocationSize = 1)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlanoAssinatura plano;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Periodicidade periodicidade;

    @Column(nullable = false)
    private Short meses;

    @Column(nullable = false)
    private Integer versao;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(nullable = false, length = 3)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String moeda = "BRL";

    @Column(name = "disponivel_venda", nullable = false)
    private boolean disponivelVenda;

    @Column(name = "vigente_desde")
    private LocalDateTime vigenteDesde;

    @Column(name = "vigente_ate")
    private LocalDateTime vigenteAte;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();
}
