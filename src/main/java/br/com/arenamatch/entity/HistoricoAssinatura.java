package br.com.arenamatch.entity;

import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Trilha só de inserção da assinatura e da nota fiscal. */
@Entity
@Table(name = "historico_assinatura")
@Getter
@Setter
public class HistoricoAssinatura {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_historico_assinatura_gen")
    @SequenceGenerator(name = "seq_historico_assinatura_gen", sequenceName = "seq_historico_assinatura", allocationSize = 1)
    private Long id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "assinatura_id")
    private Long assinaturaId;

    @Column(name = "cobranca_id")
    private Long cobrancaId;

    @Column(name = "pagamento_id")
    private Long pagamentoId;

    @Column(name = "pedido_id")
    private Long pedidoId;

    @Column(name = "evento_id")
    private Long eventoId;

    @Column(name = "operador_id")
    private Long operadorId;

    @Column(name = "nota_fiscal_id")
    private Long notaFiscalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AcaoHistoricoAssinatura acao;

    @Column(name = "estado_anterior", length = 25)
    private String estadoAnterior;

    @Column(name = "estado_novo", length = 25)
    private String estadoNovo;

    @Column(name = "plano_anterior", length = 20)
    private String planoAnterior;

    @Column(name = "plano_novo", length = 20)
    private String planoNovo;

    @Column(name = "acesso_ate_anterior")
    private LocalDateTime acessoAteAnterior;

    @Column(name = "acesso_ate_novo")
    private LocalDateTime acessoAteNovo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private OrigemHistorico origem;

    @Column(length = 500)
    private String motivo;

    @Column(name = "registrado_em", nullable = false)
    private LocalDateTime registradoEm;
}
