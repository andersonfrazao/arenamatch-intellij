package br.com.arenamatch.service;

import br.com.arenamatch.repository.ParametroSistemaRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ParametroSistemaService {

    public static final String MIN_DIAS_ANTECEDENCIA_AGENDAMENTO = "MIN_DIAS_ANTECEDENCIA_AGENDAMENTO";
    public static final String MIN_DIAS_ANTECEDENCIA_CANCELAMENTO = "MIN_DIAS_ANTECEDENCIA_CANCELAMENTO";
    public static final String DIAS_INTERVALO_AGENDAMENTO_PLANO_BASICO = "DIAS_INTERVALO_AGENDAMENTO_PLANO_BASICO";
    public static final String DIAS_TRIAL = "DIAS_TRIAL";
    public static final String DIAS_CONFIRMACAO_AUTOMATICA_PLACAR = "DIAS_CONFIRMACAO_AUTOMATICA_PLACAR";
    public static final String RAIO_MAXIMO_BUSCA_PLANO_BASICO_KM = "RAIO_MAXIMO_BUSCA_PLANO_BASICO_KM";
    // ARENA-112: prazos da cobrança.
    public static final String DIAS_TOLERANCIA_PAGAMENTO = "DIAS_TOLERANCIA_PAGAMENTO";
    public static final String DIAS_VIGENCIA_PIX = "DIAS_VIGENCIA_PIX";
    public static final String DIAS_ARREPENDIMENTO = "DIAS_ARREPENDIMENTO";
    public static final String MESES_INTERVALO_ARREPENDIMENTO = "MESES_INTERVALO_ARREPENDIMENTO";
    public static final String HORAS_EXPIRACAO_CHECKOUT = "HORAS_EXPIRACAO_CHECKOUT";
    public static final String DIAS_AVISO_VENCIMENTO_PIX = "DIAS_AVISO_VENCIMENTO_PIX";
    public static final String MINUTOS_RECONCILIACAO = "MINUTOS_RECONCILIACAO";
    // ARENA-110: emissão da NFS-e pela API.
    public static final String NFSE_EMISSAO_AUTOMATICA = "NFSE_EMISSAO_AUTOMATICA";

    private final ParametroSistemaRepository parametroSistemaRepository;

    public ParametroSistemaService(ParametroSistemaRepository parametroSistemaRepository) {
        this.parametroSistemaRepository = parametroSistemaRepository;
    }

    public int buscarInteiro(String chave, int valorPadrao) {
        return parametroSistemaRepository.findById(chave)
                .map(parametro -> converterInteiro(parametro.getValor(), valorPadrao))
                .orElse(valorPadrao);
    }

    public int buscarMinDiasAntecedenciaAgendamento() {
        return buscarInteiro(MIN_DIAS_ANTECEDENCIA_AGENDAMENTO, 3);
    }

    public int buscarMinDiasAntecedenciaCancelamento() {
        return buscarInteiro(MIN_DIAS_ANTECEDENCIA_CANCELAMENTO, 3);
    }

    public int buscarDiasIntervaloAgendamentoPlanoBasico() {
        return buscarInteiro(DIAS_INTERVALO_AGENDAMENTO_PLANO_BASICO, 15);
    }

    public int buscarDiasTrial() {
        return buscarInteiro(DIAS_TRIAL, 120);
    }

    public int buscarDiasConfirmacaoAutomaticaPlacar() {
        return buscarInteiro(DIAS_CONFIRMACAO_AUTOMATICA_PLACAR, 3);
    }

    public int buscarRaioMaximoBuscaPlanoBasicoKm() {
        return buscarInteiro(RAIO_MAXIMO_BUSCA_PLANO_BASICO_KM, 10);
    }

    public int buscarDiasToleranciaPagamento() {
        return Math.max(0, buscarInteiro(DIAS_TOLERANCIA_PAGAMENTO, 3));
    }

    public int buscarDiasVigenciaPix() {
        return Math.max(1, buscarInteiro(DIAS_VIGENCIA_PIX, 30));
    }

    public int buscarDiasArrependimento() {
        return Math.max(0, buscarInteiro(DIAS_ARREPENDIMENTO, 7));
    }

    public int buscarMesesIntervaloArrependimento() {
        return Math.max(0, buscarInteiro(MESES_INTERVALO_ARREPENDIMENTO, 12));
    }

    public int buscarHorasExpiracaoCheckout() {
        return Math.max(1, buscarInteiro(HORAS_EXPIRACAO_CHECKOUT, 24));
    }

    public List<Integer> buscarDiasAvisoVencimentoPix() {
        return buscarListaInteiros(DIAS_AVISO_VENCIMENTO_PIX, List.of(5, 1));
    }

    public int buscarMinutosReconciliacao() {
        return Math.max(1, buscarInteiro(MINUTOS_RECONCILIACAO, 15));
    }

    public boolean buscarNfseEmissaoAutomatica() {
        return parametroSistemaRepository.findById(NFSE_EMISSAO_AUTOMATICA)
                .map(parametro -> "true".equalsIgnoreCase(parametro.getValor() == null ? "" : parametro.getValor().trim()))
                .orElse(false);
    }

    /** Lista de inteiros separada por vírgula (ex.: "5,1"); valor inválido usa o padrão. */
    public List<Integer> buscarListaInteiros(String chave, List<Integer> valorPadrao) {
        return parametroSistemaRepository.findById(chave)
                .map(parametro -> converterLista(parametro.getValor(), valorPadrao))
                .orElse(valorPadrao);
    }

    public void validarDataMinimaAgendamento(LocalDate dataJogo) {
        int minDiasAntecedencia = buscarMinDiasAntecedenciaAgendamento();
        LocalDate dataMinimaPermitida = LocalDate.now().plusDays(minDiasAntecedencia);

        if (dataJogo.isBefore(dataMinimaPermitida)) {
            throw new RuntimeException(mensagemMinDiasAntecedencia(minDiasAntecedencia));
        }
    }

    public String mensagemMinDiasAntecedencia(int minDiasAntecedencia) {
        return "Para agendar um jogo, precisa ter pelo menos um intervalo de "
                + minDiasAntecedencia + " dias.";
    }

    private List<Integer> converterLista(String valor, List<Integer> valorPadrao) {
        if (valor == null || valor.isBlank()) {
            return valorPadrao;
        }
        try {
            List<Integer> lista = new ArrayList<>();
            for (String parte : valor.split(",")) {
                if (!parte.isBlank()) {
                    lista.add(Integer.parseInt(parte.trim()));
                }
            }
            return lista.isEmpty() ? valorPadrao : List.copyOf(lista);
        } catch (NumberFormatException e) {
            return valorPadrao;
        }
    }

    private int converterInteiro(String valor, int valorPadrao) {
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            return valorPadrao;
        }
    }
}
