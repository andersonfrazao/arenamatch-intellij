package br.com.arenamatch.entity;

import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.TipoCobranca;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** O que é devido por um período (ARENA-112). Sequência 1 = contratação; maior = renovação. */
@Entity
@Table(name = "cobranca")
@Getter
@Setter
public class Cobranca {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_cobranca_gen")
    @SequenceGenerator(name = "seq_cobranca_gen", sequenceName = "seq_cobranca", allocationSize = 1)
    private Long id;

    @Column(name = "assinatura_id", nullable = false)
    private Long assinaturaId;

    @Column(name = "oferta_id", nullable = false)
    private Long ofertaId;

    @Column(nullable = false, unique = true)
    private UUID referencia;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoCobranca tipo = TipoCobranca.CICLO;

    @Column(nullable = false)
    private Integer sequencia;

    @Column(name = "inicio_periodo")
    private LocalDateTime inicioPeriodo;

    @Column(name = "fim_periodo")
    private LocalDateTime fimPeriodo;

    @Column(name = "vence_em")
    private LocalDateTime venceEm;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(nullable = false, length = 3)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String moeda = "BRL";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoCobranca estado;

    @Column(name = "checkout_externo", length = 60)
    private String checkoutExterno;

    @Column(name = "checkout_url")
    private String checkoutUrl;

    @Column(name = "checkout_expira_em")
    private LocalDateTime checkoutExpiraEm;

    /** Pix na nossa tela (ARENA-123): código copia e cola do Pix gerado. */
    @Column(name = "pix_copia_cola", columnDefinition = "TEXT")
    private String pixCopiaCola;

    /** Pix na nossa tela (ARENA-123): imagem PNG do QR Code, em base64. */
    @Column(name = "pix_qr_base64", columnDefinition = "TEXT")
    private String pixQrBase64;

    @Column(name = "fatura_externa", length = 60)
    private String faturaExterna;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    @PreUpdate
    void aoAtualizar() {
        atualizadoEm = LocalDateTime.now();
    }
}
