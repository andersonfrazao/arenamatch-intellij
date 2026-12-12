package br.com.arenamatch.entity;

import br.com.arenamatch.enums.EstadoOperacaoPendente;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Outbox: comando gravado com o ato que o originou e executado depois, fora da transação. */
@Entity
@Table(name = "operacao_pendente")
@Getter
@Setter
public class OperacaoPendente {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_operacao_pendente_gen")
    @SequenceGenerator(name = "seq_operacao_pendente_gen", sequenceName = "seq_operacao_pendente", allocationSize = 1)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TipoOperacaoPendente tipo;

    @Column(name = "usuario_id")
    private Long usuarioId;

    @Column(name = "assinatura_id")
    private Long assinaturaId;

    @Column(name = "cobranca_id")
    private Long cobrancaId;

    @Column(name = "pedido_id")
    private Long pedidoId;

    @Column(name = "ajuste_id")
    private Long ajusteId;

    @Column(name = "nota_fiscal_id")
    private Long notaFiscalId;

    @Column(name = "chave_negocio", nullable = false, unique = true, length = 120)
    private String chaveNegocio;

    /** Ex.: modelo do e-mail e datas. Nunca o e-mail do usuário, lido na hora do envio. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String parametros;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoOperacaoPendente estado;

    @Column(nullable = false)
    private Integer tentativas = 0;

    @Column(name = "proxima_execucao_em", nullable = false)
    private LocalDateTime proximaExecucaoEm;

    @Column(name = "bloqueado_ate")
    private LocalDateTime bloqueadoAte;

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm;

    @Column(name = "concluida_em")
    private LocalDateTime concluidaEm;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;
}
