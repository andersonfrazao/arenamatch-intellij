package br.com.arenamatch.controller;

import br.com.arenamatch.dto.DisponibilidadeGestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaRequestDTO;
import br.com.arenamatch.dto.PaginaHistoricoGestaoPartidaDTO;
import br.com.arenamatch.service.GestaoPartidaService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/gestao-partidas")
public class GestaoPartidaController {

    private final GestaoPartidaService service;

    public GestaoPartidaController(GestaoPartidaService service) {
        this.service = service;
    }

    @GetMapping("/historico")
    public ResponseEntity<PaginaHistoricoGestaoPartidaDTO> buscarHistorico(
            @RequestParam(defaultValue = "0") int pagina) {
        return ResponseEntity.ok(service.buscarHistorico(pagina));
    }

    @GetMapping("/{partidaId}/disponibilidade")
    public ResponseEntity<DisponibilidadeGestaoPartidaDTO> consultarDisponibilidade(
            @PathVariable Long partidaId) {
        return ResponseEntity.ok(service.consultarDisponibilidade(partidaId));
    }

    @GetMapping("/{partidaId}")
    public ResponseEntity<GestaoPartidaDTO> buscar(@PathVariable Long partidaId) {
        GestaoPartidaDTO gestao = service.buscar(partidaId);
        return gestao == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(gestao);
    }

    @PutMapping("/{partidaId}/rascunho")
    public ResponseEntity<GestaoPartidaDTO> salvarRascunho(
            @PathVariable Long partidaId,
            @RequestBody GestaoPartidaRequestDTO request) {
        return ResponseEntity.ok(service.salvarRascunho(partidaId, request));
    }

    @PostMapping("/{partidaId}/publicar")
    public ResponseEntity<GestaoPartidaDTO> publicar(
            @PathVariable Long partidaId,
            @RequestBody GestaoPartidaRequestDTO request) {
        return ResponseEntity.ok(service.publicar(partidaId, request));
    }

    // ----- Jogo registrado pelo próprio time (partida_externa, ARENA-105) -----

    @GetMapping("/externas/{partidaExternaId}/disponibilidade")
    public ResponseEntity<DisponibilidadeGestaoPartidaDTO> consultarDisponibilidadeExterna(
            @PathVariable Long partidaExternaId) {
        return ResponseEntity.ok(service.consultarDisponibilidade(partidaExternaId, true));
    }

    @GetMapping("/externas/{partidaExternaId}")
    public ResponseEntity<GestaoPartidaDTO> buscarExterna(@PathVariable Long partidaExternaId) {
        GestaoPartidaDTO gestao = service.buscar(partidaExternaId, true);
        return gestao == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(gestao);
    }

    @PutMapping("/externas/{partidaExternaId}/rascunho")
    public ResponseEntity<GestaoPartidaDTO> salvarRascunhoExterna(
            @PathVariable Long partidaExternaId,
            @RequestBody GestaoPartidaRequestDTO request) {
        return ResponseEntity.ok(service.salvarRascunho(partidaExternaId, true, request));
    }

    @PostMapping("/externas/{partidaExternaId}/publicar")
    public ResponseEntity<GestaoPartidaDTO> publicarExterna(
            @PathVariable Long partidaExternaId,
            @RequestBody GestaoPartidaRequestDTO request) {
        return ResponseEntity.ok(service.publicar(partidaExternaId, true, request));
    }
}
