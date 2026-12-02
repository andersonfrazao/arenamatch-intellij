package br.com.arenamatch.controller;

import br.com.arenamatch.dto.CodigoConviteDTO;
import br.com.arenamatch.dto.ReconhecimentoJogoDTO;
import br.com.arenamatch.dto.SolicitarVinculoDTO;
import br.com.arenamatch.dto.TimeVinculoDTO;
import br.com.arenamatch.dto.VinculosDTO;
import br.com.arenamatch.service.VinculoAdversarioService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * Vínculo do adversário externo com o time cadastrado (ARENA-73). O time é sempre o do usuário autenticado;
 * as ações devolvem a tela de vínculos atualizada.
 */
@RestController
@RequestMapping("/api/vinculos")
public class VinculoController {
    private final VinculoAdversarioService service;

    public VinculoController(VinculoAdversarioService service) {
        this.service = service;
    }

    @GetMapping
    public VinculosDTO consultar() {
        return service.consultar();
    }

    @GetMapping("/times")
    public List<TimeVinculoDTO> buscarTimes(@RequestParam("nome") String nome) {
        return service.buscarTimes(nome);
    }

    @PostMapping("/pedidos")
    public VinculosDTO solicitar(@RequestBody SolicitarVinculoDTO dto) {
        return service.solicitar(dto);
    }

    @PostMapping("/codigo")
    public VinculosDTO usarCodigo(@RequestBody CodigoConviteDTO dto) {
        return service.usarCodigo(dto);
    }

    @PutMapping("/pedidos/{id}/aceite")
    public VinculosDTO aceitar(@PathVariable Long id) {
        return service.aceitar(id);
    }

    @PutMapping("/pedidos/{id}/recusa")
    public VinculosDTO recusar(@PathVariable Long id) {
        return service.recusar(id);
    }

    @PutMapping("/pedidos/{id}/cancelamento")
    public VinculosDTO cancelar(@PathVariable Long id) {
        return service.cancelar(id);
    }

    /** Desfaz o vínculo de um adversário (dono dos registros ou time vinculado). */
    @PutMapping("/adversarios/{id}/desvinculo")
    public VinculosDTO desfazer(@PathVariable Long id) {
        return service.desfazer(id);
    }

    @PutMapping("/jogos/{id}/reconhecimento")
    public VinculosDTO reconhecer(@PathVariable Long id, @RequestBody ReconhecimentoJogoDTO dto) {
        return service.reconhecer(id, dto);
    }
}
