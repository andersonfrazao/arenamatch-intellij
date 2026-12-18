package br.com.arenamatch.dto;

import lombok.Data;

/** Arquivos da nota (XML/PDF) enviados pelo admin; trafegam em base64 no JSON. */
@Data
public class ImportacaoNotaFiscalDTO {
    private byte[] xml;
    private String nomeXml;
    private byte[] pdf;
    private String nomePdf;
}
