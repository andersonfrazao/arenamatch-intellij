package br.com.arenamatch.entity;

import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.EstadoEventoGateway;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Webhook recebido: gatilho, nunca fonte. O estado é sempre consultado no gateway (ARENA-113). */
@Entity
@Table(name = "evento_gateway")
@Getter
@Setter
public class EventoGateway {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_evento_gateway_gen")
    @SequenceGenerator(name = "seq_evento_gateway_gen", sequenceName = "seq_evento_gateway", allocationSize = 1)
    private Long id;

    @Column(nullable = false, length = 20)
    private String gateway;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AmbientePagamento ambiente;

    @Column(name = "chave_evento", nullable = false, length = 80)
    private String chaveEvento;

    @Column(length = 60)
    private String topico;

    @Column(length = 60)
    private String acao;

    @Column(name = "recurso_externo", length = 60)
    private String recursoExterno;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private EstadoEventoGateway estado;

    @Column(nullable = false)
    private Integer tentativas = 0;

    @Column(name = "proxima_execucao_em")
    private LocalDateTime proximaExecucaoEm;

    @Column(name = "bloqueado_ate")
    private LocalDateTime bloqueadoAte;

    @Column(name = "recebido_em", nullable = false)
    private LocalDateTime recebidoEm;

    @Column(name = "processado_em")
    private LocalDateTime processadoEm;

    @Column(name = "ultimo_erro", length = 500)
    private String ultimoErro;
}
