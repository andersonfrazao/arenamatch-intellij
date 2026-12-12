package br.com.arenamatch.controller;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.MinhaAssinaturaDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.OfertasDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.service.AssinaturaConsultaService;
import br.com.arenamatch.service.ContratacaoAssinaturaService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Assinatura do usuário logado (ARENA-113/114/116). O usuário vem sempre do JWT. */
@RestController
@RequestMapping("/api/assinaturas")
public class AssinaturaController {

    private final AssinaturaConsultaService consultaService;
    private final ContratacaoAssinaturaService contratacaoService;

    public AssinaturaController(AssinaturaConsultaService consultaService, ContratacaoAssinaturaService contratacaoService) {
        this.consultaService = consultaService;
        this.contratacaoService = contratacaoService;
    }

    /** Pública (liberada no SecurityConfig): preços e se a venda está disponível. */
    @GetMapping("/ofertas")
    public ResponseEntity<OfertasDTO> ofertas() {
        return ResponseEntity.ok(consultaService.ofertas());
    }

    @GetMapping("/minha")
    public ResponseEntity<MinhaAssinaturaDTO> minha() {
        return ResponseEntity.ok(consultaService.minha());
    }

    @GetMapping("/minha/cobrancas")
    public ResponseEntity<List<CobrancaResumoDTO>> cobrancas() {
        return ResponseEntity.ok(consultaService.cobrancas());
    }

    @GetMapping("/minha/notas-fiscais")
    public ResponseEntity<List<NotaFiscalResumoDTO>> notasFiscais() {
        return ResponseEntity.ok(consultaService.notasFiscais());
    }

    @GetMapping("/minha/notas-fiscais/{id}/{formato}")
    public ResponseEntity<byte[]> documentoNota(@PathVariable Long id, @PathVariable String formato) {
        TipoDocumentoNotaFiscal tipo = switch (formato) {
            case "pdf" -> TipoDocumentoNotaFiscal.PDF_DANFSE;
            case "xml" -> TipoDocumentoNotaFiscal.XML_NFSE;
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
        return DocumentoResposta.de(consultaService.documentoNota(id, tipo));
    }

    @PostMapping
    public ResponseEntity<CheckoutDTO> contratar(@RequestBody ContratacaoDTO dto) {
        return ResponseEntity.ok(contratacaoService.contratar(dto));
    }

    @GetMapping("/checkout/{referencia}/situacao")
    public ResponseEntity<SituacaoCheckoutDTO> situacao(@PathVariable String referencia) {
        return ResponseEntity.ok(contratacaoService.situacao(referencia));
    }

    @PostMapping("/minha/proximo-periodo")
    public ResponseEntity<CheckoutDTO> pagarProximoPeriodo() {
        return ResponseEntity.ok(contratacaoService.pagarProximoPeriodo());
    }
}
