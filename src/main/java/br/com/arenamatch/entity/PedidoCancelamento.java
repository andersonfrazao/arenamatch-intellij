package br.com.arenamatch.entity;

import br.com.arenamatch.enums.CanalPedidoCancelamento;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Protocolo de cancelamento ou de arrependimento (ARENA-114). */
@Entity
@Table(name = "pedido_cancelamento")
@Getter
@Setter
public class PedidoCancelamento {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_pedido_cancelamento_gen")
    @SequenceGenerator(name = "seq_pedido_cancelamento_gen", sequenceName = "seq_pedido_cancelamento", allocationSize = 1)
    private Long id;

    @Column(name = "assinatura_id", nullable = false)
    private Long assinaturaId;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(nullable = false, unique = true, length = 20)
    private String protocolo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoPedidoCancelamento tipo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CanalPedidoCancelamento canal;

    @Column(name = "cobranca_id")
    private Long cobrancaId;

    @Column(name = "acesso_ate")
    private LocalDateTime acessoAte;

    @Column(name = "valor_devolver", precision = 12, scale = 2)
    private BigDecimal valorDevolver;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoPedidoCancelamento estado;

    @Column(name = "recebido_em", nullable = false)
    private LocalDateTime recebidoEm;

    @Column(name = "concluido_em")
    private LocalDateTime concluidoEm;

    @Column(name = "motivo_usuario", length = 500)
    private String motivoUsuario;
}
