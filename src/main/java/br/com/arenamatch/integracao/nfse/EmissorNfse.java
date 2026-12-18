package br.com.arenamatch.integracao.nfse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Emissor de NFS-e (ARENA-110, Parte B). Hoje só existe o simulado; o emissor real do Emissor Nacional (Sefin,
 * mTLS com certificado A1) entra quando a empresa tiver certificado e acesso à homologação (ARENA-111).
 */
public interface EmissorNfse {

    /** Dados da DPS montados a partir da nota (idDps é a chave de idempotência da emissão). */
    record Dps(String idDps, String serie, String numero, LocalDate competencia, String cnpjPrestador,
               String inscricaoMunicipal, String codigoMunicipio, String cpfTomador, String nomeTomador,
               BigDecimal valor, String descricao, String codigoTributacaoNacional, String codigoTributacaoMunicipal,
               String codigoNbs, boolean producao) {
    }

    record ResultadoEmissao(String chaveAcesso, String numeroNfse, LocalDateTime emitidaEm, byte[] xml) {
    }

    record ResultadoCancelamento(LocalDateTime canceladaEm, byte[] xmlEvento) {
    }

    /** Rejeição de negócio (não adianta repetir sem corrigir). */
    class RejeitadaException extends RuntimeException {
        public RejeitadaException(String mensagem) {
            super(mensagem);
        }
    }

    /** Falha técnica (timeout, 5xx): repetir depois de consultar pela DPS. */
    class IndisponivelException extends RuntimeException {
        public IndisponivelException(String mensagem) {
            super(mensagem);
        }
    }

    ResultadoEmissao emitir(Dps dps);

    /** Antes de repetir uma emissão sem resposta: a nota pode ter nascido. */
    Optional<ResultadoEmissao> consultarPorDps(String idDps);

    /** DANFSe em PDF (só para baixar e enviar; o documento fiscal é o XML). */
    Optional<byte[]> baixarDanfse(String chaveAcesso);

    ResultadoCancelamento cancelar(String chaveAcesso, String motivo, String justificativa);

    String nome();
}
