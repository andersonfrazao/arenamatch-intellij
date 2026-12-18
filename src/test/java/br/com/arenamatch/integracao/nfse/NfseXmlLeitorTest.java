package br.com.arenamatch.integracao.nfse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.arenamatch.integracao.nfse.EmissorNfse.Dps;
import br.com.arenamatch.integracao.nfse.EmissorNfse.ResultadoEmissao;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** ARENA-110: leitura do XML nacional da NFS-e e do evento de cancelamento, sem XXE. */
class NfseXmlLeitorTest {

    private final NfseXmlLeitor leitor = new NfseXmlLeitor();
    private final EmissorNfseSimulado emissor = new EmissorNfseSimulado(
            Clock.fixed(Instant.parse("2027-03-10T15:00:00Z"), ZoneId.of("America/Sao_Paulo")));

    @Test
    void leONotaGeradaPeloEmissorSimulado() {
        ResultadoEmissao r = emissor.emitir(dps());

        NfseXmlLeitor.DadosNfse d = leitor.lerNfse(r.xml());

        assertEquals(r.chaveAcesso(), d.chaveAcesso());
        assertEquals(r.numeroNfse(), d.numero());
        assertEquals("12345678000199", d.cnpjPrestador());
        assertEquals("52998224725", d.cpfTomador());
        assertEquals(0, new BigDecimal("19.90").compareTo(d.valor()));
        assertEquals("110301", d.codigoTributacaoNacional());
        assertFalse(d.ambienteProducao());
        assertEquals(LocalDate.of(2027, 3, 1), d.competencia());
    }

    @Test
    void emissaoRepetidaDaMesmaDpsDevolveAMesmaNota() {
        ResultadoEmissao a = emissor.emitir(dps());
        ResultadoEmissao b = emissor.emitir(dps());

        assertEquals(a.chaveAcesso(), b.chaveAcesso());
        assertTrue(emissor.consultarPorDps(dps().idDps()).isPresent());
    }

    @Test
    void leOEventoDeCancelamento() {
        ResultadoEmissao r = emissor.emitir(dps());

        NfseXmlLeitor.EventoCancelamento e = leitor.lerEventoCancelamento(emissor.cancelar(r.chaveAcesso(), "1", "Erro").xmlEvento());

        assertEquals(r.chaveAcesso(), e.chaveAcesso());
        assertEquals("101101", e.tipoEvento());
    }

    @Test
    void recusaDoctypeEEntidadeExterna() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]>
                <NFSe><infNFSe Id="NFS1"><nNFSe>&e;</nNFSe></infNFSe></NFSe>
                """;

        assertThrows(NfseXmlLeitor.XmlInvalidoException.class, () -> leitor.lerNfse(xxe.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void recusaArquivoVazioQuebradoOuDeOutroTipo() {
        assertThrows(NfseXmlLeitor.XmlInvalidoException.class, () -> leitor.lerNfse(new byte[0]));
        assertThrows(NfseXmlLeitor.XmlInvalidoException.class, () -> leitor.lerNfse("<a>".getBytes(StandardCharsets.UTF_8)));
        assertThrows(NfseXmlLeitor.XmlInvalidoException.class,
                () -> leitor.lerNfse("<nota><x/></nota>".getBytes(StandardCharsets.UTF_8)));
        assertThrows(NfseXmlLeitor.XmlInvalidoException.class,
                () -> leitor.lerEventoCancelamento("<evento/>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void leNotaComNamespaceDeProducao() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <NFSe xmlns="http://www.sped.fazenda.gov.br/nfse" versao="1.00">
                  <infNFSe Id="NFS35503082123456780001990000000000000012345678901">
                    <nNFSe>77</nNFSe><dhProc>2027-03-10T12:00:00-03:00</dhProc>
                    <emit><CNPJ>12.345.678/0001-99</CNPJ></emit>
                    <DPS><infDPS><tpAmb>1</tpAmb><dCompet>2027-03-01</dCompet>
                      <toma><CPF>529.982.247-25</CPF></toma>
                      <serv><cServ><cTribNac>11.03.01</cTribNac></cServ></serv>
                      <valores><vServPrest><vServ>19.90</vServ></vServPrest></valores>
                    </infDPS></DPS>
                  </infNFSe>
                </NFSe>
                """;

        NfseXmlLeitor.DadosNfse d = leitor.lerNfse(xml.getBytes(StandardCharsets.UTF_8));

        assertEquals("35503082123456780001990000000000000012345678901", d.chaveAcesso());
        assertEquals("12345678000199", d.cnpjPrestador());
        assertEquals("52998224725", d.cpfTomador());
        assertEquals("110301", d.codigoTributacaoNacional());
        assertTrue(d.ambienteProducao());
    }

    private static Dps dps() {
        return new Dps("DPS355030821234567800019900001000000000000001", "00001", "1", LocalDate.of(2027, 3, 1),
                "12345678000199", "123", "3550308", "52998224725", "Fulano", new BigDecimal("19.90"),
                "Assinatura PRO", "110301", "001", "123012100", false);
    }
}
