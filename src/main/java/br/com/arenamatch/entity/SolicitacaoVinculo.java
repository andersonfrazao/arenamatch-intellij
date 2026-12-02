package br.com.arenamatch.entity;

import br.com.arenamatch.enums.OrigemVinculo;
import br.com.arenamatch.enums.StatusVinculo;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/**
 * Pedido de vínculo (ARENA-73): o time de origem (dono dos registros) e o time de destino (o cadastrado,
 * que aceita ou recusa). Um pedido pode levar vários nomes do mesmo adversário.
 */
@Entity
@Table(name = "solicitacao_vinculo")
@Getter
@Setter
public class SolicitacaoVinculo {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_solicitacao_vinculo_gen")
    @SequenceGenerator(name = "seq_solicitacao_vinculo_gen", sequenceName = "seq_solicitacao_vinculo", allocationSize = 1)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "id_time_origem", nullable = false, updatable = false)
    private Time timeOrigem;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "id_time_destino", nullable = false, updatable = false)
    private Time timeDestino;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private OrigemVinculo origem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusVinculo status = StatusVinculo.PENDENTE;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "id_autor", nullable = false, updatable = false)
    private Usuario autor;

    @Column(name = "criada_em", nullable = false, updatable = false)
    private LocalDateTime criadaEm;

    @Column(name = "respondida_em")
    private LocalDateTime respondidaEm;

    @ManyToMany
    @JoinTable(name = "solicitacao_vinculo_adversario",
            joinColumns = @JoinColumn(name = "id_solicitacao"),
            inverseJoinColumns = @JoinColumn(name = "id_adversario"))
    @OrderBy("nome ASC")
    private Set<AdversarioExterno> adversarios = new LinkedHashSet<>();

    @PrePersist
    void aoCriar() {
        if (criadaEm == null) {
            criadaEm = LocalDateTime.now();
        }
    }
}
