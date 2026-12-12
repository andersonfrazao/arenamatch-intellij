package br.com.arenamatch.dto;

/** Arquivo para download (nome, tipo e conteúdo), sem expor a entidade. */
public record ArquivoDTO(String nome, String contentType, byte[] conteudo) {
}
