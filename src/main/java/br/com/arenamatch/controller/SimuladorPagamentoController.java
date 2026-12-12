package br.com.arenamatch.controller;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.service.SimuladorPagamentoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Checkout simulado (só com o gateway simulado; senão 404). Só o dono da referência pode concluir. */
@RestController
@RequestMapping("/api/pagamentos/simulador")
public class SimuladorPagamentoController {

    private final SimuladorPagamentoService simuladorService;

    public SimuladorPagamentoController(SimuladorPagamentoService simuladorService) {
        this.simuladorService = simuladorService;
    }

    /** Devolve a modalidade (CARTAO_RECORRENTE ou PIX_MENSAL) no campo url, para a tela montar o texto. */
    @GetMapping("/{referencia}")
    public ResponseEntity<CheckoutDTO> descrever(@PathVariable String referencia) {
        return ResponseEntity.ok(new CheckoutDTO(simuladorService.descreverCheckout(referencia), referencia));
    }

    @PostMapping("/{referencia}")
    public ResponseEntity<CheckoutDTO> concluir(@PathVariable String referencia, @RequestBody SimulacaoPagamentoDTO dto) {
        return ResponseEntity.ok(new CheckoutDTO(simuladorService.concluirCheckout(referencia, dto.getAcao()), referencia));
    }
}
