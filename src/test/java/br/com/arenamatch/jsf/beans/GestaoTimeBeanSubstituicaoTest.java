package br.com.arenamatch.jsf.beans;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.arenamatch.dto.AtletaDTO;
import br.com.arenamatch.dto.DisponibilidadeGestaoPartidaDTO;
import br.com.arenamatch.enums.PapelParticipacao;
import br.com.arenamatch.enums.SituacaoAtleta;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ARENA-105: listas do modal de substituição e escalação do início do jogo antes da primeira troca. */
class GestaoTimeBeanSubstituicaoTest {

    private GestaoTimeBean bean;
    private List<GestaoTimeBean.LinhaAtleta> elenco;

    @BeforeEach
    void preparar() {
        bean = new GestaoTimeBean();
        bean.setDisponibilidade(new DisponibilidadeGestaoPartidaDTO(
                true, true, true, true, true, true, null, "Mocidade FC", 1, 0, "Juventude", 1, "Prancheta disponivel."));
        elenco = new ArrayList<>();
        for (long id = 1; id <= 12; id++) {
            elenco.add(new GestaoTimeBean.LinhaAtleta(new AtletaDTO(id, "Atleta " + id, null, SituacaoAtleta.ATIVO)));
        }
        bean.setEscalacao(new ArrayList<>(elenco));
        bean.setFormacao("3-5-2");
    }

    @Test
    void colocarEmCampoTornaTitularEModalListaTodosEmCampoETodosOsReservas() {
        escalarOnzeEReservarOUltimo();

        bean.prepararSubstituicao();

        assertEquals(11, bean.getTitularesAtuais().size(), "Sai do campo: todos que estão em campo");
        assertEquals(List.of(elenco.get(11)), bean.getReservas(), "Entra no campo: todos os reservas");
        assertTrue(bean.isSubstituicaoPossivel());
        assertNull(bean.getAtletaSaiuId());
        assertNull(bean.getAtletaEntrouId());
    }

    @Test
    void substituicaoFicaIndisponivelSemReserva() {
        for (int i = 0; i < 11; i++) {
            bean.selecionarAtleta(elenco.get(i));
            bean.clicarSlot(bean.getSlotsFormacao().get(i));
        }

        assertEquals(11, bean.getTitularesAtuais().size());
        assertFalse(bean.isSubstituicaoPossivel());
    }

    @Test
    void antesDaPrimeiraTrocaOInicioDoJogoEhOQueEstaEmCampoInclusiveSemSalvar() {
        escalarOnzeEReservarOUltimo();
        var goleiro = bean.getSlotsFormacao().getFirst();

        bean.exibirEscalacaoInicial();

        assertFalse(bean.isVisaoInicialAtiva(), "sem troca não existe visão separada do início");
        assertTrue(bean.isEdicaoPranchetaPermitida());
        assertSame(elenco.get(0), bean.getOcupante(goleiro));
        // Continua editável: o reserva entra no gol e o goleiro anterior vai para o banco.
        bean.selecionarAtleta(elenco.get(11));
        bean.clicarSlot(goleiro);
        assertSame(elenco.get(11), bean.getOcupante(goleiro));
        assertEquals(PapelParticipacao.RESERVA, elenco.get(0).getPapel());
    }

    @Test
    void depoisDaTrocaOInicioDoJogoMostraQuemComecouESomenteLeitura() {
        escalarOnzeEReservarOUltimo();
        var goleiro = bean.getSlotsFormacao().getFirst();
        bean.setAtletaSaiuId(elenco.get(0).getAtleta().getId());
        bean.setAtletaEntrouId(elenco.get(11).getAtleta().getId());

        bean.registrarSubstituicao();

        assertSame(elenco.get(11), bean.getOcupante(goleiro), "em campo agora: quem entrou");
        bean.exibirEscalacaoInicial();
        assertTrue(bean.isVisaoInicialAtiva());
        assertFalse(bean.isEdicaoPranchetaPermitida());
        assertSame(elenco.get(0), bean.getOcupante(goleiro), "início do jogo: quem começou");

        bean.removerSubstituicao(bean.getSubstituicoes().getFirst());
        assertFalse(bean.isVisaoInicialAtiva(), "sem trocas, volta a ser editável mesmo com a visão inicial marcada");
        assertTrue(bean.isEdicaoPranchetaPermitida());
        assertSame(elenco.get(0), bean.getOcupante(goleiro));
    }

    @Test
    void sumulaSegueOCampoDeCimaParaBaixoComQuemSaiuEReservasNoFim() {
        escalarOnzeEReservarOUltimo();
        var extra = new GestaoTimeBean.LinhaAtleta(new AtletaDTO(13L, "Aaron Reserva", null, SituacaoAtleta.ATIVO));
        bean.getEscalacao().add(extra);
        bean.selecionarAtleta(extra);
        bean.moverSelecionadoParaReservas();
        // Sai o goleiro (Atleta 1), entra o Atleta 12 no gol.
        bean.setAtletaSaiuId(1L);
        bean.setAtletaEntrouId(12L);
        bean.registrarSubstituicao();

        List<GestaoTimeBean.LinhaAtleta> sumula = bean.getParticipantesSumula();

        assertEquals(13, sumula.size());
        for (int i = 1; i < 11; i++) {
            var anterior = sumula.get(i - 1);
            var atual = sumula.get(i);
            assertTrue(anterior.getCoordenadaY().compareTo(atual.getCoordenadaY()) < 0
                    || (anterior.getCoordenadaY().compareTo(atual.getCoordenadaY()) == 0
                        && anterior.getCoordenadaX().compareTo(atual.getCoordenadaX()) < 0),
                    "em campo: de cima para baixo e da esquerda para a direita");
        }
        assertSame(elenco.get(11), sumula.get(10), "o goleiro que entrou fecha a lista de quem está em campo");
        assertSame(elenco.get(0), sumula.get(11), "quem saiu vem depois de quem está em campo");
        assertSame(extra, sumula.get(12), "reserva que não entrou fica por último");
    }

    private void escalarOnzeEReservarOUltimo() {
        for (int i = 0; i < 11; i++) {
            bean.selecionarAtleta(elenco.get(i));
            bean.clicarSlot(bean.getSlotsFormacao().get(i));
        }
        bean.selecionarAtleta(elenco.get(11));
        bean.moverSelecionadoParaReservas();
    }
}
