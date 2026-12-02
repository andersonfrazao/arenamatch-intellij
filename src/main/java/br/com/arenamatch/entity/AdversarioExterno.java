package br.com.arenamatch.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "adversario_externo")
@Getter
@Setter
public class AdversarioExterno {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_adversario_externo_gen")
    @SequenceGenerator(name = "seq_adversario_externo_gen", sequenceName = "seq_adversario_externo", allocationSize = 1)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "id_time", nullable = false, updatable = false)
    private Time time;

    @Column(nullable = false, length = 120)
    private String nome;

    @Column(name = "nome_normalizado", nullable = false, length = 120)
    private String nomeNormalizado;

    /** Código do convite (ARENA-73): vai no link e pode ser digitado no cadastro do adversário. */
    @Column(name = "codigo_convite", nullable = false, unique = true, length = 8, updatable = false)
    private String codigoConvite;

    /** Time cadastrado que reconheceu ser este adversário (ARENA-73). Vazio enquanto não houver vínculo. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_time_vinculado")
    private Time timeVinculado;

    @Column(name = "vinculado_em")
    private LocalDateTime vinculadoEm;
}
