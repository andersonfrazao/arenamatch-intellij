package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import br.com.arenamatch.dto.CodigoConviteDTO;
import br.com.arenamatch.dto.NotificacaoDTO;
import br.com.arenamatch.dto.ReconhecimentoJogoDTO;
import br.com.arenamatch.dto.SolicitarVinculoDTO;
import br.com.arenamatch.entity.*;
import br.com.arenamatch.enums.*;
import br.com.arenamatch.repository.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class VinculoAdversarioServiceTest {
    @Mock private PartidaExternaService partidaExternaService;
    @Mock private AdversarioExternoRepository adversarios;
    @Mock private SolicitacaoVinculoRepository solicitacoes;
    @Mock private ReconhecimentoPartidaExternaRepository reconhecimentos;
    @Mock private PartidaExternaRepository partidas;
    @Mock private TimeRepository times;
    @Mock private SimpMessagingTemplate mensageria;
    @InjectMocks private VinculoAdversarioService service;

    private Time timeA;
    private Time timeB;

    @BeforeEach
    void preparar() {
        timeA = time(1L, "Real Várzea");
        timeB = time(2L, "União FC");
    }

    // ---------------------------------------------------------------- nomes parecidos e código

    @Test
    void chaveDoNomeIgnoraAcentoPontuacaoEPalavrasGenericas() {
        assertEquals("uniao", VinculoAdversarioService.chaveDoNome("União F.C."));
        assertEquals("uniao", VinculoAdversarioService.chaveDoNome("  uniao  "));
        assertEquals("uniaoleste", VinculoAdversarioService.chaveDoNome("E.C. União da Leste"));
    }

    @Test
    void nomesParecidosPrecisamDeTrechoSignificativo() {
        assertTrue(VinculoAdversarioService.parecidos("uniao", "uniao"));
        assertTrue(VinculoAdversarioService.parecidos("uniao", "uniaoleste"));
        assertFalse(VinculoAdversarioService.parecidos("sao", "saopaulo"), "trecho curto demais");
        assertFalse(VinculoAdversarioService.parecidos("", "uniao"));
    }

    @Test
    void codigoAceitaOQueAPessoaDigitouMasRecusaFormatoInvalido() {
        assertEquals("K7M2QX9A", CodigoConviteService.normalizar(" k7m2-qx9a "));
        assertNull(CodigoConviteService.normalizar("K7M2QX9"), "curto");
        assertNull(CodigoConviteService.normalizar("K7M2QX0A"), "0 não faz parte do alfabeto");
        assertNull(CodigoConviteService.normalizar(null));
    }

    @Test
    void codigoGeradoUsaSoOAlfabetoETentaDeNovoNaColisao() {
        when(adversarios.existsByCodigoConvite(anyString())).thenReturn(true, false);
        String codigo = new CodigoConviteService(adversarios).gerar();
        assertEquals(codigo, CodigoConviteService.normalizar(codigo));
        verify(adversarios, times(2)).existsByCodigoConvite(anyString());
    }

    // ---------------------------------------------------------------- pedido pela busca

    @Test
    void donoDosRegistrosPedeVinculoDeVariosNomes() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        AdversarioExterno uniaoFc = adversario(11L, "União FC", timeA);
        autenticar(timeA);
        when(times.findById(2L)).thenReturn(Optional.of(timeB));
        when(adversarios.travarPorIds(any())).thenReturn(List.of(uniao, uniaoFc));

        service.solicitar(pedido(2L, 10L, 11L));

        ArgumentCaptor<SolicitacaoVinculo> salvo = ArgumentCaptor.forClass(SolicitacaoVinculo.class);
        verify(solicitacoes).save(salvo.capture());
        assertEquals(OrigemVinculo.BUSCA, salvo.getValue().getOrigem());
        assertSame(timeB, salvo.getValue().getTimeDestino());
        assertEquals(2, salvo.getValue().getAdversarios().size());
        verify(mensageria).convertAndSend(eq("/topic/notificacoes/2"), any(Object.class));
    }

    @Test
    void naoPedeVinculoDeAdversarioDeOutroTime() {
        autenticar(timeA);
        when(times.findById(2L)).thenReturn(Optional.of(timeB));
        when(adversarios.travarPorIds(any())).thenReturn(List.of(adversario(10L, "União", timeB)));

        assertStatus(HttpStatus.NOT_FOUND, () -> service.solicitar(pedido(2L, 10L)));
        verify(solicitacoes, never()).save(any());
    }

    @Test
    void naoPedeVinculoDeNomeJaVinculado() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        uniao.setTimeVinculado(time(3L, "Outro"));
        autenticar(timeA);
        when(times.findById(2L)).thenReturn(Optional.of(timeB));
        when(adversarios.travarPorIds(any())).thenReturn(List.of(uniao));

        assertStatus(HttpStatus.CONFLICT, () -> service.solicitar(pedido(2L, 10L)));
    }

    @Test
    void naoPedeVinculoComPedidoAbertoParaOMesmoNome() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        autenticar(timeA);
        when(times.findById(2L)).thenReturn(Optional.of(timeB));
        when(adversarios.travarPorIds(any())).thenReturn(List.of(uniao));
        when(solicitacoes.buscarPendentesComAdversarios(any())).thenReturn(List.of(pedidoPendente(50L, timeA, timeB, uniao)));

        assertStatus(HttpStatus.CONFLICT, () -> service.solicitar(pedido(2L, 10L)));
        verify(solicitacoes, never()).save(any());
    }

    @Test
    void naoPedeVinculoComOProprioTime() {
        autenticar(timeA);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.solicitar(pedido(1L, 10L)));
    }

    @Test
    void naoPedeVinculoComTimeInativo() {
        timeB.getResponsavel().setStatusUsuario(StatusUsuario.INATIVO);
        autenticar(timeA);
        when(times.findById(2L)).thenReturn(Optional.of(timeB));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.solicitar(pedido(2L, 10L)));
    }

    // ---------------------------------------------------------------- código do convite

    @Test
    void codigoDoConviteViraPedidoParaOTimeConvidado() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        autenticar(timeB);
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.of(uniao));
        when(adversarios.travarPorIds(List.of(10L))).thenReturn(List.of(uniao));

        service.usarCodigo(new CodigoConviteDTO("k7m2qx9a"));

        ArgumentCaptor<SolicitacaoVinculo> salvo = ArgumentCaptor.forClass(SolicitacaoVinculo.class);
        verify(solicitacoes).save(salvo.capture());
        assertEquals(OrigemVinculo.CONVITE, salvo.getValue().getOrigem());
        assertSame(timeA, salvo.getValue().getTimeOrigem());
        assertSame(timeB, salvo.getValue().getTimeDestino());
    }

    @Test
    void codigoDoProprioTimeNaoServe() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        autenticar(timeA);
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.of(uniao));
        when(adversarios.travarPorIds(List.of(10L))).thenReturn(List.of(uniao));

        assertStatus(HttpStatus.BAD_REQUEST, () -> service.usarCodigo(new CodigoConviteDTO("K7M2QX9A")));
    }

    @Test
    void usarOCodigoDeNovoNaoDuplicaOPedido() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        autenticar(timeB);
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.of(uniao));
        when(adversarios.travarPorIds(List.of(10L))).thenReturn(List.of(uniao));
        when(solicitacoes.buscarPendentesComAdversarios(any())).thenReturn(List.of(pedidoPendente(50L, timeA, timeB, uniao)));

        service.usarCodigo(new CodigoConviteDTO("K7M2QX9A"));

        verify(solicitacoes, never()).save(any());
    }

    @Test
    void codigoInexistenteOuInvalido() {
        autenticar(timeB);
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.usarCodigo(new CodigoConviteDTO("abc")));
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.empty());
        assertStatus(HttpStatus.NOT_FOUND, () -> service.usarCodigo(new CodigoConviteDTO("K7M2QX9A")));
    }

    @Test
    void cadastroAceitaCodigoVazioERecusaCodigoJaUsado() {
        assertDoesNotThrow(() -> service.validarCodigoDoCadastro("  "));
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        uniao.setTimeVinculado(time(3L, "Outro"));
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.of(uniao));
        assertStatus(HttpStatus.CONFLICT, () -> service.validarCodigoDoCadastro("K7M2QX9A"));
    }

    @Test
    void cadastroSegueMesmoSeOConviteNaoValerMais() {
        when(adversarios.findByCodigoConvite("K7M2QX9A")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> service.registrarConviteDoCadastro("K7M2QX9A", timeB, timeB.getResponsavel()));
        verify(solicitacoes, never()).save(any());
    }

    // ---------------------------------------------------------------- resposta ao pedido

    @Test
    void aceitarVinculaTodosOsNomesDoPedido() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        AdversarioExterno uniaoFc = adversario(11L, "União FC", timeA);
        SolicitacaoVinculo pedido = pedidoPendente(50L, timeA, timeB, uniao, uniaoFc);
        autenticar(timeB);
        when(solicitacoes.travarPorId(50L)).thenReturn(Optional.of(pedido));
        when(adversarios.travarPorIds(any())).thenReturn(List.of(uniao, uniaoFc));

        service.aceitar(50L);

        assertSame(timeB, uniao.getTimeVinculado());
        assertSame(timeB, uniaoFc.getTimeVinculado());
        assertNotNull(uniao.getVinculadoEm());
        assertEquals(StatusVinculo.ACEITA, pedido.getStatus());
        assertNotNull(pedido.getRespondidaEm());
    }

    @Test
    void soODestinoAceitaESoAOrigemCancela() {
        SolicitacaoVinculo pedido = pedidoPendente(50L, timeA, timeB, adversario(10L, "União", timeA));
        when(solicitacoes.travarPorId(50L)).thenReturn(Optional.of(pedido));

        autenticar(timeA);
        assertStatus(HttpStatus.NOT_FOUND, () -> service.aceitar(50L));
        autenticar(timeB);
        assertStatus(HttpStatus.NOT_FOUND, () -> service.cancelar(50L));
        assertEquals(StatusVinculo.PENDENTE, pedido.getStatus());
    }

    @Test
    void pedidoJaRespondidoNaoMuda() {
        SolicitacaoVinculo pedido = pedidoPendente(50L, timeA, timeB, adversario(10L, "União", timeA));
        pedido.setStatus(StatusVinculo.RECUSADA);
        autenticar(timeB);
        when(solicitacoes.travarPorId(50L)).thenReturn(Optional.of(pedido));
        assertStatus(HttpStatus.CONFLICT, () -> service.aceitar(50L));
    }

    @Test
    void desfazerPeloTimeVinculadoApagaAsRespostasEMantemOsJogos() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        uniao.setTimeVinculado(timeB);
        uniao.setVinculadoEm(LocalDateTime.now());
        autenticar(timeB);
        when(adversarios.travarPorIds(List.of(10L))).thenReturn(List.of(uniao));

        service.desfazer(10L);

        assertNull(uniao.getTimeVinculado());
        assertNull(uniao.getVinculadoEm());
        verify(reconhecimentos).apagarDoAdversario(10L, 2L);
        verify(partidas, never()).delete(any());
    }

    @Test
    void terceiroNaoDesfazVinculo() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        uniao.setTimeVinculado(timeB);
        autenticar(time(3L, "Outro"));
        when(adversarios.travarPorIds(List.of(10L))).thenReturn(List.of(uniao));

        assertStatus(HttpStatus.NOT_FOUND, () -> service.desfazer(10L));
        assertSame(timeB, uniao.getTimeVinculado());
    }

    // ---------------------------------------------------------------- revisão dos jogos

    @Test
    void timeVinculadoConfirmaJogo() {
        PartidaExterna jogo = jogoVinculado();
        autenticar(timeB);
        when(partidas.findById(100L)).thenReturn(Optional.of(jogo));
        when(reconhecimentos.findById(100L)).thenReturn(Optional.empty());

        service.reconhecer(100L, resposta(SituacaoReconhecimento.CONFIRMADA, "ignorado", null));

        ArgumentCaptor<ReconhecimentoPartidaExterna> salvo = ArgumentCaptor.forClass(ReconhecimentoPartidaExterna.class);
        verify(reconhecimentos).save(salvo.capture());
        assertEquals(SituacaoReconhecimento.CONFIRMADA, salvo.getValue().getSituacao());
        assertEquals(2L, salvo.getValue().getIdTime());
        assertNull(salvo.getValue().getMotivo());
    }

    @Test
    void contestarExigeMotivo() {
        autenticar(timeB);
        when(partidas.findById(100L)).thenReturn(Optional.of(jogoVinculado()));
        assertStatus(HttpStatus.BAD_REQUEST,
                () -> service.reconhecer(100L, resposta(SituacaoReconhecimento.CONTESTADA, "  ", null)));
        verify(reconhecimentos, never()).save(any());
    }

    @Test
    void duplicadoPrecisaSerDoMesmoDiaEModalidade() {
        PartidaExterna jogo = jogoVinculado();
        PartidaExterna propria = new PartidaExterna();
        propria.setId(200L);
        propria.setTime(timeB);
        propria.setModalidade(Modalidade.FUTEBOL_CAMPO);
        propria.setDataHoraInicio(jogo.getDataHoraInicio().plusDays(1));
        autenticar(timeB);
        when(partidas.findById(100L)).thenReturn(Optional.of(jogo));
        when(partidas.findByIdAndTimeId(200L, 2L)).thenReturn(Optional.of(propria));

        assertStatus(HttpStatus.BAD_REQUEST,
                () -> service.reconhecer(100L, resposta(SituacaoReconhecimento.DUPLICADA, null, 200L)));

        propria.setDataHoraInicio(jogo.getDataHoraInicio().withHour(9));
        when(reconhecimentos.findById(100L)).thenReturn(Optional.empty());
        service.reconhecer(100L, resposta(SituacaoReconhecimento.DUPLICADA, null, 200L));
        ArgumentCaptor<ReconhecimentoPartidaExterna> salvo = ArgumentCaptor.forClass(ReconhecimentoPartidaExterna.class);
        verify(reconhecimentos).save(salvo.capture());
        assertEquals(200L, salvo.getValue().getIdPartidaDuplicada());
    }

    @Test
    void naoRevisaJogoSemPlacarOuDeOutroVinculo() {
        PartidaExterna jogo = jogoVinculado();
        jogo.setGolsMandante(null);
        autenticar(timeB);
        when(partidas.findById(100L)).thenReturn(Optional.of(jogo));
        assertStatus(HttpStatus.CONFLICT,
                () -> service.reconhecer(100L, resposta(SituacaoReconhecimento.CONFIRMADA, null, null)));

        autenticar(time(3L, "Outro"));
        assertStatus(HttpStatus.NOT_FOUND,
                () -> service.reconhecer(100L, resposta(SituacaoReconhecimento.CONFIRMADA, null, null)));
    }

    // ---------------------------------------------------------------- avisos

    @Test
    void avisosTrazemPedidosEJogosParaRevisar() {
        when(solicitacoes.buscarRecebidas(2L, StatusVinculo.PENDENTE))
                .thenReturn(List.of(pedidoPendente(50L, timeA, timeB, adversario(10L, "União", timeA))));
        when(partidas.contarJogosParaRevisar(2L)).thenReturn(3L);

        List<NotificacaoDTO> avisos = service.avisos(2L);

        assertEquals(List.of("VINCULO", "VINCULO_REVISAO"), avisos.stream().map(NotificacaoDTO::getTipo).toList());
        assertTrue(avisos.get(0).getSubtitulo().contains("Real Várzea"));
        assertTrue(avisos.get(1).getSubtitulo().startsWith("3 jogos"));
    }

    // ---------------------------------------------------------------- apoio

    private void autenticar(Time time) {
        when(partidaExternaService.buscarTimeAutenticado()).thenReturn(time);
    }

    private static Time time(Long id, String nome) {
        Usuario responsavel = new Usuario();
        responsavel.setId(id * 100);
        responsavel.setStatusUsuario(StatusUsuario.ATIVO);
        Time time = new Time();
        time.setId(id);
        time.setNome(nome);
        time.setResponsavel(responsavel);
        return time;
    }

    private static AdversarioExterno adversario(Long id, String nome, Time dono) {
        AdversarioExterno adversario = new AdversarioExterno();
        adversario.setId(id);
        adversario.setNome(nome);
        adversario.setNomeNormalizado(nome.toLowerCase());
        adversario.setTime(dono);
        adversario.setCodigoConvite("K7M2QX9A");
        return adversario;
    }

    private static SolicitacaoVinculo pedidoPendente(Long id, Time origem, Time destino, AdversarioExterno... nomes) {
        SolicitacaoVinculo pedido = new SolicitacaoVinculo();
        pedido.setId(id);
        pedido.setTimeOrigem(origem);
        pedido.setTimeDestino(destino);
        pedido.setOrigem(OrigemVinculo.BUSCA);
        pedido.setStatus(StatusVinculo.PENDENTE);
        pedido.setCriadaEm(LocalDateTime.now());
        pedido.getAdversarios().addAll(List.of(nomes));
        return pedido;
    }

    private PartidaExterna jogoVinculado() {
        AdversarioExterno uniao = adversario(10L, "União", timeA);
        uniao.setTimeVinculado(timeB);
        PartidaExterna jogo = new PartidaExterna();
        jogo.setId(100L);
        jogo.setTime(timeA);
        jogo.setAdversario(uniao);
        jogo.setNomeAdversario("União");
        jogo.setModalidade(Modalidade.FUTEBOL_CAMPO);
        jogo.setMando(MandoPartida.MANDANTE);
        jogo.setDataHoraInicio(LocalDateTime.of(2026, 11, 14, 15, 0));
        jogo.setGolsMandante(2);
        jogo.setGolsVisitante(1);
        return jogo;
    }

    private static SolicitarVinculoDTO pedido(Long destino, Long... idsAdversarios) {
        SolicitarVinculoDTO dto = new SolicitarVinculoDTO();
        dto.setIdTimeDestino(destino);
        dto.setIdsAdversarios(List.of(idsAdversarios));
        return dto;
    }

    private static ReconhecimentoJogoDTO resposta(SituacaoReconhecimento situacao, String motivo, Long duplicada) {
        ReconhecimentoJogoDTO dto = new ReconhecimentoJogoDTO();
        dto.setSituacao(situacao);
        dto.setMotivo(motivo);
        dto.setIdPartidaDuplicada(duplicada);
        return dto;
    }

    private static void assertStatus(HttpStatus esperado, org.junit.jupiter.api.function.Executable acao) {
        ResponseStatusException erro = assertThrows(ResponseStatusException.class, acao);
        assertEquals(esperado, erro.getStatusCode());
    }
}
