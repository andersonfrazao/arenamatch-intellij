package br.com.arenamatch.controller;

import br.com.arenamatch.dto.ConfiguracaoNfseDTO;
import br.com.arenamatch.dto.DadosPortalNotaFiscalDTO;
import br.com.arenamatch.dto.ImportacaoNotaFiscalDTO;
import br.com.arenamatch.dto.PaginaNotasFiscaisDTO;
import br.com.arenamatch.dto.ResultadoImportacaoNotaDTO;
import br.com.arenamatch.dto.ResumoNotasFiscaisDTO;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.service.AdminNotaFiscalService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Notas fiscais (ARENA-110). /api/admin/** exige ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin/notas-fiscais")
public class AdminNotaFiscalController {

    private final AdminNotaFiscalService service;

    public AdminNotaFiscalController(AdminNotaFiscalService service) {
        this.service = service;
    }

    @GetMapping("/resumo")
    public ResponseEntity<ResumoNotasFiscaisDTO> resumo() {
        return ResponseEntity.ok(service.resumo());
    }

    @GetMapping
    public ResponseEntity<PaginaNotasFiscaisDTO> listar(
            @RequestParam(value = "situacao", required = false) String situacao,
            @RequestParam(value = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(value = "ate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(value = "termo", required = false) String termo,
            @RequestParam(value = "pagina", defaultValue = "0") int pagina,
            @RequestParam(value = "tamanho", defaultValue = "20") int tamanho) {
        return ResponseEntity.ok(service.listar(situacao, desde, ate, termo, pagina, tamanho));
    }

    @GetMapping("/{id}/dados-portal")
    public ResponseEntity<DadosPortalNotaFiscalDTO> dadosPortal(@PathVariable Long id) {
        return ResponseEntity.ok(service.dadosPortal(id));
    }

    @PostMapping("/{id}/importacao")
    public ResponseEntity<ResultadoImportacaoNotaDTO> importar(@PathVariable Long id, @RequestBody ImportacaoNotaFiscalDTO dto) {
        return ResponseEntity.ok(service.importar(id, dto.getXml(), dto.getNomeXml(), dto.getPdf(), dto.getNomePdf()));
    }

    @PostMapping("/{id}/pdf")
    public ResponseEntity<ResultadoImportacaoNotaDTO> anexarPdf(@PathVariable Long id, @RequestBody ImportacaoNotaFiscalDTO dto) {
        return ResponseEntity.ok(service.anexarPdf(id, dto.getPdf(), dto.getNomePdf()));
    }

    @PostMapping("/{id}/cancelamento-importado")
    public ResponseEntity<ResultadoImportacaoNotaDTO> importarCancelamento(@PathVariable Long id,
                                                                           @RequestBody ImportacaoNotaFiscalDTO dto) {
        return ResponseEntity.ok(service.importarCancelamento(id, dto.getXml(), dto.getNomeXml()));
    }

    @PostMapping("/{id}/reenvio")
    public ResponseEntity<Void> reenviar(@PathVariable Long id) {
        service.reenviar(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/emissao")
    public ResponseEntity<Void> emitir(@PathVariable Long id) {
        service.emitirAgora(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/cancelamento")
    public ResponseEntity<Void> cancelar(@PathVariable Long id) {
        service.cancelarAgora(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/configuracao")
    public ResponseEntity<ResumoNotasFiscaisDTO> configurar(@RequestBody ConfiguracaoNfseDTO dto) {
        return ResponseEntity.ok(service.configurar(Boolean.TRUE.equals(dto.getEmissaoAutomatica())));
    }

    @GetMapping("/{id}/documentos/{formato}")
    public ResponseEntity<byte[]> documento(@PathVariable Long id, @PathVariable String formato) {
        TipoDocumentoNotaFiscal tipo = switch (formato) {
            case "pdf" -> TipoDocumentoNotaFiscal.PDF_DANFSE;
            case "xml" -> TipoDocumentoNotaFiscal.XML_NFSE;
            case "xml-cancelamento" -> TipoDocumentoNotaFiscal.XML_EVENTO_CANCELAMENTO;
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
        return DocumentoResposta.de(service.documento(id, tipo));
    }
}
