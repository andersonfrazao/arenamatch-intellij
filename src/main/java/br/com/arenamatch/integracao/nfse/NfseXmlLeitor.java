package br.com.arenamatch.integracao.nfse;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Lê o XML da NFS-e do padrão nacional (e o XML do evento de cancelamento) sem depender de namespace.
 * Seguro contra XXE: DOCTYPE proibido, entidades externas e XInclude desligados.
 */
@Component
public class NfseXmlLeitor {

    /** Dados conferidos na importação. ambienteProducao: tpAmb 1 = produção, 2 = homologação. */
    public record DadosNfse(String chaveAcesso, String numero, String cnpjPrestador, String cpfTomador, BigDecimal valor,
                            String codigoTributacaoNacional, boolean ambienteProducao, LocalDate competencia,
                            LocalDateTime emitidaEm) {
    }

    /** Evento de cancelamento (tpEvento 101101) de uma NFS-e. */
    public record EventoCancelamento(String chaveAcesso, String tipoEvento, LocalDateTime registradoEm) {
    }

    public static class XmlInvalidoException extends RuntimeException {
        public XmlInvalidoException(String mensagem) {
            super(mensagem);
        }
    }

    public DadosNfse lerNfse(byte[] xml) {
        Document doc = parse(xml);
        Element inf = primeiro(doc.getDocumentElement(), "infNFSe");
        if (inf == null) {
            throw new XmlInvalidoException("O arquivo não é o XML de uma NFS-e do padrão nacional.");
        }
        String id = inf.getAttribute("Id");
        String chave = id == null ? null : id.replaceFirst("^NFS", "").trim();
        if (chave == null || chave.isBlank()) {
            throw new XmlInvalidoException("O XML não tem a chave de acesso da NFS-e.");
        }
        Element emit = primeiro(inf, "emit");
        Element toma = primeiro(doc.getDocumentElement(), "toma");
        String vServ = textoDe(doc.getDocumentElement(), "vServ");
        String tpAmb = textoDe(doc.getDocumentElement(), "tpAmb");
        String compet = textoDe(doc.getDocumentElement(), "dCompet");
        String dhProc = textoDe(inf, "dhProc");
        return new DadosNfse(
                chave,
                textoDe(inf, "nNFSe"),
                emit != null ? apenasDigitos(textoDe(emit, "CNPJ")) : apenasDigitos(textoDe(doc.getDocumentElement(), "CNPJ")),
                toma != null ? apenasDigitos(textoDe(toma, "CPF")) : null,
                vServ != null ? new BigDecimal(vServ.trim()) : null,
                apenasDigitos(textoDe(doc.getDocumentElement(), "cTribNac")),
                "1".equals(tpAmb == null ? null : tpAmb.trim()),
                compet != null ? LocalDate.parse(compet.trim().substring(0, 10)) : null,
                dataHora(dhProc));
    }

    public EventoCancelamento lerEventoCancelamento(byte[] xml) {
        Document doc = parse(xml);
        String chave = textoDe(doc.getDocumentElement(), "chNFSe");
        if (chave == null || chave.isBlank()) {
            throw new XmlInvalidoException("O arquivo não é o XML de um evento de NFS-e.");
        }
        String tipo = primeiro(doc.getDocumentElement(), "e101101") != null ? "101101"
                : textoDe(doc.getDocumentElement(), "tpEvento");
        return new EventoCancelamento(chave.trim(), tipo, dataHora(textoDe(doc.getDocumentElement(), "dhProc")));
    }

    // ------------------------------------------------------------------ apoio

    static Document parse(byte[] xml) {
        if (xml == null || xml.length == 0) {
            throw new XmlInvalidoException("Arquivo XML vazio.");
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b.parse(new ByteArrayInputStream(xml));
        } catch (XmlInvalidoException e) {
            throw e;
        } catch (Exception e) {
            throw new XmlInvalidoException("Não foi possível ler o XML (arquivo inválido ou com DOCTYPE).");
        }
    }

    private static Element primeiro(Element raiz, String nomeLocal) {
        if (raiz == null) {
            return null;
        }
        if (nomeLocal.equals(raiz.getLocalName())) {
            return raiz;
        }
        NodeList lista = raiz.getElementsByTagNameNS("*", nomeLocal);
        return lista.getLength() > 0 ? (Element) lista.item(0) : null;
    }

    private static String textoDe(Element raiz, String nomeLocal) {
        Element e = primeiro(raiz, nomeLocal);
        if (e == null) {
            return null;
        }
        Node filho = e.getFirstChild();
        return filho == null ? null : e.getTextContent();
    }

    private static String apenasDigitos(String v) {
        return v == null ? null : v.replaceAll("\\D", "");
    }

    private static LocalDateTime dataHora(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        try {
            return OffsetDateTime.parse(t).toLocalDateTime();
        } catch (Exception e) {
            try {
                return LocalDateTime.parse(t.length() > 19 ? t.substring(0, 19) : t);
            } catch (Exception ignorada) {
                return null;
            }
        }
    }
}
