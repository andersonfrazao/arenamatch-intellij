package br.com.arenamatch.jsf.beans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.dto.EventoAgendaDTO;
import br.com.arenamatch.dto.PlacarPartidaExternaDTO;
import br.com.arenamatch.jsf.client.AgendaClient;
import br.com.arenamatch.jsf.client.LigaClient;
import br.com.arenamatch.jsf.client.PartidaExternaClient;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/** ARENA-71: placar e cancelamento dos jogos registrados pelo próprio time, na Minha Agenda. */
@ExtendWith(MockitoExtension.class)
class MinhaAgendaBeanRegistroManualTest {

    @Mock private AgendaClient agendaClient;
    @Mock private LigaClient ligaClient;
    @Mock private PartidaExternaClient partidaExternaClient;
    @InjectMocks private MinhaAgendaBean bean;

    private final FacesContext contexto = mock(FacesContext.class);
    private MockedStatic<FacesContext> faces;

    @BeforeEach
    void configurar() {
        bean.setMeuTimeId(7L);
        lenient().when(agendaClient.buscarCalendario(anyLong(), any())).thenReturn(new ArrayList<>());
        lenient().when(agendaClient.buscarTodosMeusJogos(anyLong())).thenReturn(new ArrayList<>());
        lenient().when(ligaClient.buscarConvitesParaAgenda(anyLong())).thenReturn(new ArrayList<>());
        faces = mockStatic(FacesContext.class);
        faces.when(FacesContext::getCurrentInstance).thenReturn(contexto);
    }

    @AfterEach
    void fechar() {
        faces.close();
    }

    private static EventoAgendaDTO evento(long id) {
        EventoAgendaDTO evento = new EventoAgendaDTO();
        evento.setIdPartidaExterna(id);
        evento.setRegistroManual(true);
        return evento;
    }

    @Test
    void cadaCartaoTemOProprioPlacar() {
        bean.placarManual(evento(1)).setGolsMandante(3);
        assertNotSame(bean.placarManual(evento(1)), bean.placarManual(evento(2)));
        assertNull(bean.placarManual(evento(2)).getGolsMandante());
    }

    @Test
    void exigeOsDoisValoresAntesDeChamarAApi() {
        EventoAgendaDTO jogo = evento(1);
        bean.placarManual(jogo).setGolsMandante(2);
        bean.salvarPlacarManual(jogo);
        verify(partidaExternaClient, never()).informarPlacar(anyLong(), any());
        verify(contexto).addMessage(isNull(), argThat((FacesMessage m) -> m.getSeverity() == FacesMessage.SEVERITY_ERROR));
    }

    @Test
    void salvaZeroAZeroExplicitoELimpaOsCampos() {
        EventoAgendaDTO jogo = evento(1);
        bean.placarManual(jogo).setGolsMandante(0);
        bean.placarManual(jogo).setGolsVisitante(0);
        bean.salvarPlacarManual(jogo);
        verify(partidaExternaClient).informarPlacar(eq(1L),
                argThat(p -> Integer.valueOf(0).equals(p.getGolsMandante()) && Integer.valueOf(0).equals(p.getGolsVisitante())));
        assertNull(bean.placarManual(jogo).getGolsMandante());
    }

    @Test
    void corrigirAbreComOPlacarAtualEVoltarDescarta() {
        EventoAgendaDTO jogo = evento(1);
        jogo.setGolsMandante(1);
        jogo.setGolsVisitante(2);
        bean.prepararCancelamentoManual(jogo);
        bean.corrigirPlacarManual(jogo);
        assertEquals(1L, bean.getIdManualCorrigindoPlacar());
        assertNull(bean.getIdManualEmCancelamento(), "só uma ação aberta por vez");
        assertEquals(2, bean.placarManual(jogo).getGolsVisitante());
        bean.placarManual(jogo).setGolsVisitante(5);
        bean.desistirCorrecaoPlacar();
        assertNull(bean.getIdManualCorrigindoPlacar());
        assertNull(bean.placarManual(jogo).getGolsVisitante());
    }

    @Test
    void cancelarMostraOErroDaApiEMantemAConfirmacaoAberta() {
        EventoAgendaDTO jogo = evento(1);
        bean.prepararCancelamentoManual(jogo);
        when(partidaExternaClient.cancelar(1L)).thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", null,
                "Jogo não encontrado na sua agenda.".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
        bean.confirmarCancelamentoManual(jogo);
        assertEquals(1L, bean.getIdManualEmCancelamento());
        verify(contexto).addMessage(isNull(), argThat((FacesMessage m) -> "Jogo não encontrado na sua agenda.".equals(m.getDetail())));
    }

    @Test
    void cancelarComSucessoFechaAConfirmacao() {
        EventoAgendaDTO jogo = evento(1);
        bean.prepararCancelamentoManual(jogo);
        bean.confirmarCancelamentoManual(jogo);
        verify(partidaExternaClient).cancelar(1L);
        assertNull(bean.getIdManualEmCancelamento());
    }
}
