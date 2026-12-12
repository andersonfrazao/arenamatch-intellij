package br.com.arenamatch.entity;

import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.PlanoAssinatura;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Um período de direito de acesso, sempre [inicioEm, fimEm) (ARENA-112). */
@Entity
@Table(name = "concessao_acesso")
@Getter
@Setter
public class ConcessaoAcesso {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_concessao_acesso_gen")
    @SequenceGenerator(name = "seq_concessao_acesso_gen", sequenceName = "seq_concessao_acesso", allocationSize = 1)
    private Long id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlanoAssinatura plano;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private OrigemConcessao origem;

    @Column(name = "cobranca_id")
    private Long cobrancaId;

    /** Determinística (PAGAMENTO:cobranca:123, TRIAL:cadastro:u45...): reprocessar nunca duplica. */
    @Column(name = "chave_origem", nullable = false, unique = true, length = 80)
    private String chaveOrigem;

    @Column(name = "inicio_em", nullable = false)
    private LocalDateTime inicioEm;

    @Column(name = "fim_em", nullable = false)
    private LocalDateTime fimEm;

    @Column(name = "revogada_em")
    private LocalDateTime revogadaEm;

    @Column(name = "motivo_revogacao", length = 200)
    private String motivoRevogacao;

    @Column(name = "operador_id")
    private Long operadorId;

    @Column(length = 500)
    private String motivo;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    public boolean isAtiva() {
        return revogadaEm == null;
    }

    public boolean cobre(LocalDateTime instante) {
        return isAtiva() && !inicioEm.isAfter(instante) && fimEm.isAfter(instante);
    }
}
