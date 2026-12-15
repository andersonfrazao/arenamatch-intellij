package br.com.arenamatch.controller;

import br.com.arenamatch.dto.AlterarVendaDTO;
import br.com.arenamatch.dto.IncluirPilotoVendaDTO;
import br.com.arenamatch.dto.LiberacaoVendaDTO;
import br.com.arenamatch.service.LiberacaoVendaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liberação gradual da venda do PRO: abrir para todos e contas piloto (ARENA-119). /api/admin/** exige ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin/assinaturas/venda")
public class AdminLiberacaoVendaController {

    private final LiberacaoVendaService liberacaoVendaService;

    public AdminLiberacaoVendaController(LiberacaoVendaService liberacaoVendaService) {
        this.liberacaoVendaService = liberacaoVendaService;
    }

    @GetMapping
    public ResponseEntity<LiberacaoVendaDTO> situacao() {
        return ResponseEntity.ok(liberacaoVendaService.situacao());
    }

    @PutMapping
    public ResponseEntity<LiberacaoVendaDTO> alterar(@RequestBody AlterarVendaDTO dto) {
        return ResponseEntity.ok(liberacaoVendaService.alterarVenda(dto));
    }

    @PostMapping("/pilotos")
    public ResponseEntity<LiberacaoVendaDTO> incluirPiloto(@RequestBody IncluirPilotoVendaDTO dto) {
        return ResponseEntity.ok(liberacaoVendaService.incluirPiloto(dto));
    }

    @DeleteMapping("/pilotos/{usuarioId}")
    public ResponseEntity<LiberacaoVendaDTO> removerPiloto(@PathVariable Long usuarioId) {
        return ResponseEntity.ok(liberacaoVendaService.removerPiloto(usuarioId));
    }
}
