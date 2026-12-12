package br.com.arenamatch.entity;

import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.MotivoEncerramento;
import br.com.arenamatch.enums.OrigemAssinatura;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** O contrato do usuário com o gateway de pagamento (ARENA-112/113). */
@Entity
@Table(name = "assinatura")
@Getter
@Setter
public class Assinatura {

    public static final String GATEWAY_MERCADO_PAGO = "MERCADO_PAGO";

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_assinatura_gen")
    @SequenceGenerator(name = "seq_assinatura_gen", sequenceName = "seq_assinatura", allocationSize = 1)
    private Long id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "oferta_id", nullable = false)
    private Long ofertaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ModalidadeAssinatura modalidade;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrigemAssinatura origem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private EstadoAssinatura estado;

    @Column(nullable = false, unique = true)
    private UUID referencia;

    @Column(nullable = false, length = 20)
    private String gateway = GATEWAY_MERCADO_PAGO;

    @Column(name = "conta_recebedora", length = 30)
    private String contaRecebedora;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AmbientePagamento ambiente;

    @Column(name = "contrato_externo", length = 60)
    private String contratoExterno;

    @Column(name = "checkout_url")
    private String checkoutUrl;

    @Column(name = "checkout_expira_em")
    private LocalDateTime checkoutExpiraEm;

    @Column(name = "aceite_termos_em")
    private LocalDateTime aceiteTermosEm;

    @Column(name = "versao_termos", length = 20)
    private String versaoTermos;

    /** Aprovação do 1º pagamento: âncora dos ciclos do cartão. */
    @Column(name = "inicio_em")
    private LocalDateTime inicioEm;

    /** Cache do fim da última concessão PAGAMENTO. */
    @Column(name = "pago_ate")
    private LocalDateTime pagoAte;

    @Column(name = "proxima_cobranca_em")
    private LocalDateTime proximaCobrancaEm;

    @Column(name = "cancelamento_solicitado_em")
    private LocalDateTime cancelamentoSolicitadoEm;

    @Column(name = "encerrada_em")
    private LocalDateTime encerradaEm;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo_encerramento", length = 30)
    private MotivoEncerramento motivoEncerramento;

    /** Última sincronização sob demanda com o gateway (limite de uma a cada 5 s). */
    @Column(name = "sincronizada_em")
    private LocalDateTime sincronizadaEm;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    @Version
    private Long versao;

    public boolean isCartao() {
        return modalidade == ModalidadeAssinatura.CARTAO_RECORRENTE;
    }

    @PreUpdate
    void aoAtualizar() {
        atualizadoEm = LocalDateTime.now();
    }
}
