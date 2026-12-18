package br.com.arenamatch.integracao.nfse;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Emissor simulado (dados mockados): gera um XML no formato do padrão nacional, com tpAmb 2 (homologação), e um
 * PDF mínimo. Nunca vale como documento fiscal. O estado fica em memória e se perde ao reiniciar o app.
 */
@Component
@ConditionalOnProperty(name = "arenamatch.nfse.emissor", havingValue = "simulado", matchIfMissing = true)
public class EmissorNfseSimulado implements EmissorNfse {

    private final Clock clock;
    private final Map<String, ResultadoEmissao> porDps = new ConcurrentHashMap<>();
    private final Map<String, ResultadoEmissao> porChave = new ConcurrentHashMap<>();
    private final AtomicLong sequencia = new AtomicLong(1000);
    private volatile boolean indisponivel;
    private volatile boolean rejeitar;

    public EmissorNfseSimulado(Clock clock) {
        this.clock = clock;
    }

    @Override
    public ResultadoEmissao emitir(Dps dps) {
        verificar();
        ResultadoEmissao existente = porDps.get(dps.idDps());
        if (existente != null) {
            return existente;
        }
        if (rejeitar) {
            throw new RejeitadaException("E0001 - Rejeição simulada pelo emissor de teste.");
        }
        LocalDateTime agora = LocalDateTime.now(clock);
        String numero = String.valueOf(sequencia.incrementAndGet());
        String chave = String.format("%7s%s%s%013d", dps.codigoMunicipio(), "2", dps.cnpjPrestador(), Long.parseLong(numero))
                .replace(' ', '0');
        chave = (chave + "0000000000000000000000000000000000000000000000000000").substring(0, 50);
        byte[] xml = montarXml(dps, chave, numero, agora).getBytes(StandardCharsets.UTF_8);
        ResultadoEmissao r = new ResultadoEmissao(chave, numero, agora, xml);
        porDps.put(dps.idDps(), r);
        porChave.put(chave, r);
        return r;
    }

    @Override
    public Optional<ResultadoEmissao> consultarPorDps(String idDps) {
        verificar();
        return Optional.ofNullable(porDps.get(idDps));
    }

    @Override
    public Optional<byte[]> baixarDanfse(String chaveAcesso) {
        verificar();
        ResultadoEmissao r = porChave.get(chaveAcesso);
        return r == null ? Optional.empty() : Optional.of(pdfMinimo("DANFSe SIMULADA - sem valor fiscal - NFS-e " + r.numeroNfse()));
    }

    @Override
    public ResultadoCancelamento cancelar(String chaveAcesso, String motivo, String justificativa) {
        verificar();
        LocalDateTime agora = LocalDateTime.now(clock);
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <evento xmlns="http://www.sped.fazenda.gov.br/nfse" versao="1.00">
                  <infEvento Id="EVT%s101101001">
                    <dhProc>%s</dhProc>
                    <pedRegEvento><infPedReg><tpAmb>2</tpAmb><chNFSe>%s</chNFSe>
                      <e101101><xDesc>Cancelamento de NFS-e</xDesc><cMotivo>1</cMotivo><xMotivo>%s</xMotivo></e101101>
                    </infPedReg></pedRegEvento>
                  </infEvento>
                </evento>
                """.formatted(chaveAcesso, agora.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "-03:00", chaveAcesso,
                escapar(justificativa));
        return new ResultadoCancelamento(agora, xml.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String nome() {
        return "simulado";
    }

    public void setIndisponivel(boolean indisponivel) {
        this.indisponivel = indisponivel;
    }

    public void setRejeitar(boolean rejeitar) {
        this.rejeitar = rejeitar;
    }

    private void verificar() {
        if (indisponivel) {
            throw new IndisponivelException("Emissor simulado indisponível.");
        }
    }

    private static String montarXml(Dps d, String chave, String numero, LocalDateTime agora) {
        String dh = agora.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "-03:00";
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <NFSe xmlns="http://www.sped.fazenda.gov.br/nfse" versao="1.00">
                  <infNFSe Id="NFS%s">
                    <xLocEmi>Sao Paulo</xLocEmi>
                    <nNFSe>%s</nNFSe>
                    <dhProc>%s</dhProc>
                    <emit><CNPJ>%s</CNPJ><IM>%s</IM><xNome>JCS INFO LTDA</xNome></emit>
                    <valores><vLiq>%s</vLiq></valores>
                    <DPS versao="1.00">
                      <infDPS Id="%s">
                        <tpAmb>2</tpAmb>
                        <dhEmi>%s</dhEmi>
                        <serie>%s</serie>
                        <nDPS>%s</nDPS>
                        <dCompet>%s</dCompet>
                        <prest><CNPJ>%s</CNPJ></prest>
                        <toma><CPF>%s</CPF><xNome>%s</xNome></toma>
                        <serv><cServ><cTribNac>%s</cTribNac><cTribMun>%s</cTribMun><xDescServ>%s</xDescServ><cNBS>%s</cNBS></cServ></serv>
                        <valores><vServPrest><vServ>%s</vServ></vServPrest></valores>
                      </infDPS>
                    </DPS>
                  </infNFSe>
                </NFSe>
                """.formatted(chave, numero, dh, d.cnpjPrestador(), d.inscricaoMunicipal(), d.valor().toPlainString(),
                d.idDps(), dh, d.serie(), d.numero(), d.competencia(), d.cnpjPrestador(), d.cpfTomador(),
                escapar(d.nomeTomador()), d.codigoTributacaoNacional(), d.codigoTributacaoMunicipal(), escapar(d.descricao()),
                d.codigoNbs(), d.valor().toPlainString());
    }

    /** PDF válido de uma página com uma linha de texto (sem biblioteca). */
    static byte[] pdfMinimo(String texto) {
        String t = texto.replace("\\", "").replace("(", "").replace(")", "");
        String conteudo = "BT /F1 14 Tf 50 780 Td (" + t + ") Tj ET";
        String[] objetos = {
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length " + conteudo.length() + " >>\nstream\n" + conteudo + "\nendstream",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
        };
        StringBuilder sb = new StringBuilder("%PDF-1.4\n");
        int[] offsets = new int[objetos.length];
        for (int i = 0; i < objetos.length; i++) {
            offsets[i] = sb.length();
            sb.append(i + 1).append(" 0 obj\n").append(objetos[i]).append("\nendobj\n");
        }
        int xref = sb.length();
        sb.append("xref\n0 ").append(objetos.length + 1).append("\n0000000000 65535 f \n");
        for (int o : offsets) {
            sb.append(String.format("%010d 00000 n \n", o));
        }
        sb.append("trailer\n<< /Size ").append(objetos.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref)
                .append("\n%%EOF\n");
        return sb.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String escapar(String v) {
        if (v == null) {
            return "";
        }
        return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
