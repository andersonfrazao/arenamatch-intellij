package br.com.arenamatch.controller;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.MinhaAssinaturaDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.OfertasDTO;
import br.com.arenamatch.dto.PreviaCancelamentoDTO;
import br.com.arenamatch.dto.ProtocoloDTO;
import br.com.arenamatch.dto.PixDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.dto.SolicitacaoCancelamentoDTO;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.service.AssinaturaConsultaService;
import br.com.arenamatch.service.CancelamentoAssinaturaService;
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
    private final CancelamentoAssinaturaService cancelamentoService;

    public AssinaturaController(AssinaturaConsultaService consultaService, ContratacaoAssinaturaService contratacaoService,
                                CancelamentoAssinaturaService cancelamentoService) {
        this.consultaService = consultaService;
        this.contratacaoService = contratacaoService;
        this.cancelamentoService = cancelamentoService;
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

    /** Pix na nossa tela (ARENA-123): código, QR Code e situação do Pix de uma cobrança do usuário. */
    @GetMapping("/pix/{referencia}")
    public ResponseEntity<PixDTO> pix(@PathVariable String referencia) {
        return ResponseEntity.ok(contratacaoService.pix(referencia));
    }

    @PostMapping("/minha/proximo-periodo")
    public ResponseEntity<CheckoutDTO> pagarProximoPeriodo() {
        return ResponseEntity.ok(contratacaoService.pagarProximoPeriodo());
    }

    @GetMapping("/minha/cancelamento/previa")
    public ResponseEntity<PreviaCancelamentoDTO> previaCancelamento() {
        return ResponseEntity.ok(cancelamentoService.previa());
    }

    @PostMapping("/minha/cancelamento")
    public ResponseEntity<ProtocoloDTO> cancelar(@RequestBody(required = false) SolicitacaoCancelamentoDTO dto) {
        return ResponseEntity.ok(cancelamentoService.cancelar(dto != null ? dto.getMotivo() : null));
    }

    @PostMapping("/minha/arrependimento")
    public ResponseEntity<ProtocoloDTO> arrepender(@RequestBody(required = false) SolicitacaoCancelamentoDTO dto) {
        return ResponseEntity.ok(cancelamentoService.arrepender(dto != null ? dto.getMotivo() : null));
    }

    /** Reativação no Pix. No cartão, a reativação é uma nova contratação (POST /api/assinaturas). */
    @PostMapping("/minha/reativacao")
    public ResponseEntity<ProtocoloDTO> reativar() {
        return ResponseEntity.ok(cancelamentoService.reativarPix());
    }
}
