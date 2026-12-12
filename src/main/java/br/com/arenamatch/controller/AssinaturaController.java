package br.com.arenamatch.controller;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.service.ContratacaoAssinaturaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Assinatura do usuário logado (ARENA-113/114/116). O usuário vem sempre do JWT. */
@RestController
@RequestMapping("/api/assinaturas")
public class AssinaturaController {

    private final ContratacaoAssinaturaService contratacaoService;

    public AssinaturaController(ContratacaoAssinaturaService contratacaoService) {
        this.contratacaoService = contratacaoService;
    }

    @PostMapping
    public ResponseEntity<CheckoutDTO> contratar(@RequestBody ContratacaoDTO dto) {
        return ResponseEntity.ok(contratacaoService.contratar(dto));
    }

    @GetMapping("/checkout/{referencia}/situacao")
    public ResponseEntity<SituacaoCheckoutDTO> situacao(@PathVariable String referencia) {
        return ResponseEntity.ok(contratacaoService.situacao(referencia));
    }
}
