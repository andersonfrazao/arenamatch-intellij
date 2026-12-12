package br.com.arenamatch.config;

import br.com.arenamatch.enums.AmbienteNfse;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Dados fiscais da empresa e configuração do Emissor Nacional (ARENA-110). Ficam em propriedades
 * (com variável de ambiente para sobrescrever), não em parametro_sistema, que guarda prazos de negócio.
 */
@Component
@ConfigurationProperties("arenamatch.nfse")
@Getter
@Setter
public class NfseProperties {

    public static final String EMISSOR_SIMULADO = "simulado";

    private AmbienteNfse ambiente = AmbienteNfse.HOMOLOGACAO;
    /** simulado (padrão) ou nacional (exige o certificado A1). */
    private String emissor = EMISSOR_SIMULADO;
    private String cnpjPrestador = "11803549000130";
    private String razaoSocial = "JCS INFO LTDA";
    private String inscricaoMunicipal = "000000040515320";
    private String codigoMunicipio = "3550308";
    /** 01.03.01: o único código permitido pelo CNAE da empresa. */
    private String codigoTributacaoNacional = "010301";
    private String codigoTributacaoMunicipal = "099";
    private String codigoNbs = "115090000";
    private String serieDps = "70000";
    private String motivoCancelamento = "Servico nao prestado";
    private String justificativaCancelamento =
            "Desistencia do cliente no prazo de arrependimento (art. 49 do CDC), valor devolvido integralmente";
    private String certificadoPath;
    private String certificadoSenha;
    /** Tamanho máximo de cada arquivo importado (XML e PDF). */
    private int tamanhoMaximoArquivoBytes = 1024 * 1024;

    public boolean isEmissorSimulado() {
        return EMISSOR_SIMULADO.equalsIgnoreCase(emissor);
    }

    /** Código no formato do portal: 01.03.01. */
    public String getCodigoTributacaoNacionalFormatado() {
        String c = codigoTributacaoNacional == null ? "" : codigoTributacaoNacional.replaceAll("\\D", "");
        return c.length() == 6 ? c.substring(0, 2) + "." + c.substring(2, 4) + "." + c.substring(4, 6) : c;
    }
}
