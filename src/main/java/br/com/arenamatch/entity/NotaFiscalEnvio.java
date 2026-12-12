package br.com.arenamatch.entity;

import br.com.arenamatch.enums.OrigemEnvioNotaFiscal;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Um e-mail da nota ao cliente (ARENA-110). */
@Entity
@Table(name = "nota_fiscal_envio")
@Getter
@Setter
public class NotaFiscalEnvio {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_nota_fiscal_envio_gen")
    @SequenceGenerator(name = "seq_nota_fiscal_envio_gen", sequenceName = "seq_nota_fiscal_envio", allocationSize = 1)
    private Long id;

    @Column(name = "nota_fiscal_id", nullable = false)
    private Long notaFiscalId;

    @Column(name = "email_destino", nullable = false, length = 150)
    private String emailDestino;

    @Column(name = "enviado_em", nullable = false)
    private LocalDateTime enviadoEm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private OrigemEnvioNotaFiscal origem;

    @Column(name = "admin_id")
    private Long adminId;

    @Column(nullable = false)
    private boolean sucesso;

    @Column(length = 300)
    private String erro;
}
