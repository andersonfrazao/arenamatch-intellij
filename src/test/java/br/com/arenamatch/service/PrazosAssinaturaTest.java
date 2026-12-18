package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** ARENA-112/115: ciclos do cartão pela âncora, tolerância e arrependimento até 23:59:59 do último dia. */
class PrazosAssinaturaTest {

    @Test
    void cicloDoCartaoSempreCalculadoPelaAncora() {
        LocalDateTime ancora = LocalDateTime.of(2027, 1, 31, 10, 0);

        assertEquals(LocalDateTime.of(2027, 2, 28, 10, 0), PrazosAssinatura.fimCiclo(ancora, 1));
        // Não "escorrega" para o dia 28 depois de fevereiro: volta ao 31 a partir da âncora.
        assertEquals(LocalDateTime.of(2027, 3, 31, 10, 0), PrazosAssinatura.fimCiclo(ancora, 2));
        assertEquals(LocalDateTime.of(2027, 4, 30, 10, 0), PrazosAssinatura.fimCiclo(ancora, 3));
        assertEquals(LocalDateTime.of(2027, 3, 31, 10, 0), PrazosAssinatura.inicioCiclo(ancora, 3));
    }

    @Test
    void anoBissextoEViradaDeAno() {
        assertEquals(LocalDateTime.of(2028, 2, 29, 8, 0),
                PrazosAssinatura.fimCiclo(LocalDateTime.of(2028, 1, 31, 8, 0), 1));
        assertEquals(LocalDateTime.of(2029, 2, 28, 8, 0),
                PrazosAssinatura.fimCiclo(LocalDateTime.of(2028, 2, 29, 8, 0), 12));
        assertEquals(LocalDateTime.of(2028, 1, 15, 20, 0),
                PrazosAssinatura.fimCiclo(LocalDateTime.of(2027, 12, 15, 20, 0), 1));
    }

    @Test
    void cicloEmUsaIntervaloSemiaberto() {
        LocalDateTime ancora = LocalDateTime.of(2027, 1, 10, 0, 0);

        assertEquals(1, PrazosAssinatura.cicloEm(ancora, ancora));
        assertEquals(1, PrazosAssinatura.cicloEm(ancora, LocalDateTime.of(2027, 2, 9, 23, 59, 59)));
        assertEquals(2, PrazosAssinatura.cicloEm(ancora, LocalDateTime.of(2027, 2, 10, 0, 0)));
        assertEquals(13, PrazosAssinatura.cicloEm(ancora, LocalDateTime.of(2028, 1, 10, 0, 0)));
    }

    @Test
    void toleranciaVaiAteOFimDoTerceiroDia() {
        LocalDateTime vencimento = LocalDateTime.of(2027, 3, 10, 14, 30);

        // Fim exclusivo: meia-noite de 14/03, ou seja, acesso até 13/03 23:59:59.
        assertEquals(LocalDateTime.of(2027, 3, 14, 0, 0), PrazosAssinatura.fimTolerancia(vencimento, 3));
        assertEquals(LocalDateTime.of(2027, 3, 11, 0, 0), PrazosAssinatura.fimTolerancia(vencimento, 0));
        assertEquals(LocalDateTime.of(2028, 1, 2, 0, 0),
                PrazosAssinatura.fimTolerancia(LocalDateTime.of(2027, 12, 30, 9, 0), 2));
    }

    @Test
    void arrependimentoDeSeteDiasContaDaAprovacao() {
        LocalDateTime aprovado = LocalDateTime.of(2027, 5, 1, 23, 50);

        assertEquals(LocalDateTime.of(2027, 5, 9, 0, 0), PrazosAssinatura.fimArrependimento(aprovado, 7));
    }

    @Test
    void maiorIgnoraNulos() {
        LocalDateTime a = LocalDateTime.of(2027, 1, 1, 0, 0);
        LocalDateTime b = a.plusDays(1);

        assertEquals(b, PrazosAssinatura.maior(a, b));
        assertEquals(b, PrazosAssinatura.maior(b, a));
        assertEquals(a, PrazosAssinatura.maior(null, a));
        assertEquals(a, PrazosAssinatura.maior(a, null));
    }
}
