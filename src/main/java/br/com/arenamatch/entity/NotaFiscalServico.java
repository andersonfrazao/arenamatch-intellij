package br.com.arenamatch.entity;

import br.com.arenamatch.enums.AmbienteNfse;
import br.com.arenamatch.enums.OrigemNotaFiscal;
import br.com.arenamatch.enums.StatusNotaFiscal;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** NFS-e de um pagamento aprovado, com o retrato do tomador no momento do pagamento (ARENA-110). */
@Entity
@Table(name = "nota_fiscal_servico")
@Getter
@Setter
public class NotaFiscalServico {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_nota_fiscal_servico_gen")
    @SequenceGenerator(name = "seq_nota_fiscal_servico_gen", sequenceName = "seq_nota_fiscal_servico", allocationSize = 1)
    private Long id;

    @Column(name = "cobranca_id", nullable = false, unique = true)
    private Long cobrancaId;

    @Column(name = "pagamento_id", nullable = false)
    private Long pagamentoId;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private AmbienteNfse ambiente;

    @Column(name = "serie_dps", length = 10)
    private String serieDps;

    @Column(name = "numero_dps", length = 20)
    private String numeroDps;

    @Column(name = "id_dps", length = 60)
    private String idDps;

    @Column(name = "chave_acesso", length = 60)
    private String chaveAcesso;

    @Column(name = "numero_nfse", length = 20)
    private String numeroNfse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatusNotaFiscal status;

    @Enumerated(EnumType.STRING)
    @Column(name = "origem_emissao", length = 10)
    private OrigemNotaFiscal origemEmissao;

    @Enumerated(EnumType.STRING)
    @Column(name = "origem_cancelamento", length = 10)
    private OrigemNotaFiscal origemCancelamento;

    @Column(nullable = false)
    private Integer tentativas = 0;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;

    @Column(name = "tomador_cpf", nullable = false, length = 11)
    private String tomadorCpf;

    @Column(name = "tomador_nome", nullable = false, length = 150)
    private String tomadorNome;

    @Column(name = "valor_servico", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorServico;

    @Column(nullable = false)
    private LocalDate competencia;

    @Column(name = "periodo_inicio", nullable = false)
    private LocalDateTime periodoInicio;

    @Column(name = "periodo_fim", nullable = false)
    private LocalDateTime periodoFim;

    @Column(nullable = false, length = 500)
    private String descricao;

    @Column(name = "codigo_tributacao_nacional", nullable = false, length = 10)
    private String codigoTributacaoNacional;

    @Column(name = "codigo_tributacao_municipal", nullable = false, length = 10)
    private String codigoTributacaoMunicipal;

    @Column(name = "codigo_nbs", nullable = false, length = 12)
    private String codigoNbs;

    @Column(name = "emitida_em")
    private LocalDateTime emitidaEm;

    @Column(name = "cancelada_em")
    private LocalDateTime canceladaEm;

    @Column(name = "motivo_cancelamento", length = 500)
    private String motivoCancelamento;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    @Version
    private Long versao;

    @PreUpdate
    void aoAtualizar() {
        atualizadoEm = LocalDateTime.now();
    }
}
