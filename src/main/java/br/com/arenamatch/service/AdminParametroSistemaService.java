package br.com.arenamatch.service;

import br.com.arenamatch.dto.AdminParametroSistemaDTO;
import br.com.arenamatch.dto.AdminParametroSistemaEdicaoDTO;
import br.com.arenamatch.entity.ParametroSistema;
import br.com.arenamatch.repository.ParametroSistemaRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminParametroSistemaService {

    private final ParametroSistemaRepository parametroSistemaRepository;
    private final AdminParametroSistemaMapper mapper;

    public AdminParametroSistemaService(ParametroSistemaRepository parametroSistemaRepository,
                                        AdminParametroSistemaMapper mapper) {
        this.parametroSistemaRepository = parametroSistemaRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<AdminParametroSistemaDTO> listarParametros() {
        // ARENA-119: a venda só é aberta em Admin > Assinaturas > Venda, que confere o gateway antes.
        return parametroSistemaRepository.findAll()
                .stream()
                .filter(p -> !LiberacaoVendaService.PAGAMENTO_VENDA_HABILITADA.equals(p.getChave()))
                .sorted((a, b) -> a.getChave().compareToIgnoreCase(b.getChave()))
                .map(mapper::toDto)
                .toList();
    }

    @Transactional
    public AdminParametroSistemaDTO atualizarParametro(AdminParametroSistemaEdicaoDTO dto) {
        if (dto.getChave() == null || dto.getChave().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parametro nao informado.");
        }
        if (dto.getValor() == null || dto.getValor().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valor do parametro nao pode ficar vazio.");
        }

        if (LiberacaoVendaService.PAGAMENTO_VENDA_HABILITADA.equals(dto.getChave())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A venda é aberta em Admin > Assinaturas > Venda.");
        }
        ParametroSistema parametro = parametroSistemaRepository.findById(dto.getChave())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Parametro nao encontrado."));

        validarValorConhecido(parametro.getChave(), dto.getValor().trim());
        parametro.setValor(dto.getValor().trim());
        return mapper.toDto(parametroSistemaRepository.save(parametro));
    }

    private void validarValorConhecido(String chave, String valor) {
        if (ParametroSistemaService.MIN_DIAS_ANTECEDENCIA_AGENDAMENTO.equals(chave)
                || ParametroSistemaService.MIN_DIAS_ANTECEDENCIA_CANCELAMENTO.equals(chave)
                || ParametroSistemaService.DIAS_INTERVALO_AGENDAMENTO_PLANO_BASICO.equals(chave)
                || ParametroSistemaService.DIAS_TRIAL.equals(chave)
                || ParametroSistemaService.DIAS_CONFIRMACAO_AUTOMATICA_PLACAR.equals(chave)
                || ParametroSistemaService.RAIO_MAXIMO_BUSCA_PLANO_BASICO_KM.equals(chave)
                || ParametroSistemaService.DIAS_TOLERANCIA_PAGAMENTO.equals(chave)
                || ParametroSistemaService.DIAS_VIGENCIA_PIX.equals(chave)
                || ParametroSistemaService.DIAS_ARREPENDIMENTO.equals(chave)
                || ParametroSistemaService.MESES_INTERVALO_ARREPENDIMENTO.equals(chave)
                || ParametroSistemaService.HORAS_EXPIRACAO_CHECKOUT.equals(chave)
                || ParametroSistemaService.MINUTOS_RECONCILIACAO.equals(chave)) {
            try {
                int numero = Integer.parseInt(valor);
                if (numero < 0) {
                    throw new NumberFormatException("negativo");
                }
            } catch (NumberFormatException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este parametro exige um numero inteiro positivo.");
            }
        }
        if (ParametroSistemaService.DIAS_ARREPENDIMENTO.equals(chave) && Integer.parseInt(valor) < 7) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O prazo de arrependimento não pode ser menor que 7 dias (CDC art. 49).");
        }
        if ((ParametroSistemaService.DIAS_VIGENCIA_PIX.equals(chave) || ParametroSistemaService.MINUTOS_RECONCILIACAO.equals(chave)
                || ParametroSistemaService.HORAS_EXPIRACAO_CHECKOUT.equals(chave)) && Integer.parseInt(valor) < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Este parametro exige um numero maior que zero.");
        }
        if (ParametroSistemaService.NFSE_EMISSAO_AUTOMATICA.equals(chave) && !valor.equals("true") && !valor.equals("false")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use true ou false.");
        }
        if (ParametroSistemaService.DIAS_AVISO_VENCIMENTO_PIX.equals(chave) && !valor.matches("\\d{1,2}(\\s*,\\s*\\d{1,2})*")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe os dias separados por vírgula, por exemplo 5,1.");
        }
    }
}
