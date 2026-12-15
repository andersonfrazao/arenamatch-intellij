package br.com.arenamatch.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Conta que vê a venda do PRO mesmo com ela fechada para todos (ARENA-119). */
@Entity
@Table(name = "piloto_venda")
@Getter
@Setter
public class PilotoVenda {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_piloto_venda_gen")
    @SequenceGenerator(name = "seq_piloto_venda_gen", sequenceName = "seq_piloto_venda", allocationSize = 1)
    private Long id;

    @Column(name = "usuario_id", nullable = false, unique = true)
    private Long usuarioId;

    @Column(name = "incluido_em", nullable = false)
    private LocalDateTime incluidoEm;

    @Column(name = "incluido_por")
    private Long incluidoPor;

    @Column(length = 200)
    private String observacao;
}
