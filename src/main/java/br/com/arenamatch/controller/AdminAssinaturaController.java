package br.com.arenamatch.controller;

import br.com.arenamatch.dto.AdminAssinaturaDetalheDTO;
import br.com.arenamatch.dto.EstenderTesteDTO;
import br.com.arenamatch.dto.PendenciasPagamentoDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.service.AdminAssinaturaService;
import br.com.arenamatch.service.SimuladorPagamentoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Assinaturas e pendências de pagamento (ARENA-112/113/119). /api/admin/** exige ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin/assinaturas")
public class AdminAssinaturaController {

    private final AdminAssinaturaService adminAssinaturaService;
    private final SimuladorPagamentoService simuladorService;

    public AdminAssinaturaController(AdminAssinaturaService adminAssinaturaService, SimuladorPagamentoService simuladorService) {
        this.adminAssinaturaService = adminAssinaturaService;
        this.simuladorService = simuladorService;
    }

    @GetMapping("/usuarios/{usuarioId}")
    public ResponseEntity<AdminAssinaturaDetalheDTO> detalhe(@PathVariable Long usuarioId) {
        return ResponseEntity.ok(adminAssinaturaService.detalhe(usuarioId));
    }

    @PostMapping("/usuarios/{usuarioId}/teste")
    public ResponseEntity<AdminAssinaturaDetalheDTO> estenderTeste(@PathVariable Long usuarioId, @RequestBody EstenderTesteDTO dto) {
        return ResponseEntity.ok(adminAssinaturaService.estenderTeste(usuarioId, dto));
    }

    @PostMapping("/usuarios/{usuarioId}/reconciliacao")
    public ResponseEntity<AdminAssinaturaDetalheDTO> reconciliar(@PathVariable Long usuarioId) {
        return ResponseEntity.ok(adminAssinaturaService.reconciliar(usuarioId));
    }

    @PostMapping("/usuarios/{usuarioId}/simulador")
    public ResponseEntity<AdminAssinaturaDetalheDTO> simular(@PathVariable Long usuarioId, @RequestBody SimulacaoPagamentoDTO dto) {
        return ResponseEntity.ok(simuladorService.acaoAdmin(usuarioId, dto));
    }

    @GetMapping("/pendencias")
    public ResponseEntity<PendenciasPagamentoDTO> pendencias() {
        return ResponseEntity.ok(adminAssinaturaService.pendencias());
    }

    @PostMapping("/eventos/{id}/reprocessamento")
    public ResponseEntity<PendenciasPagamentoDTO> reprocessarEvento(@PathVariable Long id) {
        return ResponseEntity.ok(adminAssinaturaService.reprocessarEvento(id));
    }

    @PostMapping("/operacoes/{id}/reprocessamento")
    public ResponseEntity<PendenciasPagamentoDTO> reprocessarOperacao(@PathVariable Long id) {
        return ResponseEntity.ok(adminAssinaturaService.reprocessarOperacao(id));
    }
}
