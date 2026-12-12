package br.com.arenamatch.entity;

import br.com.arenamatch.enums.OrigemDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** XML ou PDF de uma nota, guardado no banco (ARENA-110). */
@Entity
@Table(name = "nota_fiscal_documento")
@Getter
@Setter
public class NotaFiscalDocumento {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seq_nota_fiscal_documento_gen")
    @SequenceGenerator(name = "seq_nota_fiscal_documento_gen", sequenceName = "seq_nota_fiscal_documento", allocationSize = 1)
    private Long id;

    @Column(name = "nota_fiscal_id", nullable = false)
    private Long notaFiscalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TipoDocumentoNotaFiscal tipo;

    @Column(name = "nome_arquivo", nullable = false, length = 150)
    private String nomeArquivo;

    @Column(name = "content_type", nullable = false, length = 60)
    private String contentType;

    @Column(name = "tamanho_bytes", nullable = false)
    private Integer tamanhoBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Basic(fetch = FetchType.LAZY)
    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] conteudo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private OrigemDocumentoNotaFiscal origem;

    @Column(name = "admin_id")
    private Long adminId;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();
}
