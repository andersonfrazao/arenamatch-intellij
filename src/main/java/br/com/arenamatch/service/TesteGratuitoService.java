package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Teste gratuito (ARENA-112): concessão no cadastro, "Estender teste" do admin e migração dos 120 dias
 * com o fim do PRO manual. O teste concede PREMIUM, que inclui o PRO.
 */
@Service
public class TesteGratuitoService {

    private static final Logger LOG = LoggerFactory.getLogger(TesteGratuitoService.class);
    static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final UsuarioRepository usuarioRepository;
    private final ConcessaoAcessoService concessaoService;
    private final ConcessaoAcessoRepository concessaoRepository;
    private final AssinaturaRepository assinaturaRepository;
    private final ParametroSistemaService parametroService;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final PagamentoProperties pagamentoProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public TesteGratuitoService(UsuarioRepository usuarioRepository, ConcessaoAcessoService concessaoService,
                                ConcessaoAcessoRepository concessaoRepository, AssinaturaRepository assinaturaRepository,
                                ParametroSistemaService parametroService, HistoricoAssinaturaService historicoService,
                                OperacaoPendenteService operacaoService, PagamentoProperties pagamentoProperties,
                                TransactionTemplate transactionTemplate, Clock clock) {
        this.usuarioRepository = usuarioRepository;
        this.concessaoService = concessaoService;
        this.concessaoRepository = concessaoRepository;
        this.assinaturaRepository = assinaturaRepository;
        this.parametroService = parametroService;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.pagamentoProperties = pagamentoProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Cadastro novo: DIAS_TRIAL dias de PRO e PREMIUM. */
    @Transactional
    public Usuario concederTesteCadastro(Usuario usuario) {
        Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElse(usuario);
        LocalDateTime agora = agora();
        LocalDateTime fim = agora.plusDays(parametroService.buscarDiasTrial());
        concessaoService.conceder(travado.getId(), PlanoAssinatura.PREMIUM, OrigemConcessao.TRIAL, null,
                "TRIAL:cadastro:u" + travado.getId(), agora, fim, null, "Teste do cadastro");
        historicoService.registrar(travado.getId(), AcaoHistoricoAssinatura.TESTE_CONCEDIDO, OrigemHistorico.USUARIO,
                h -> h.setAcessoAteNovo(fim));
        return concessaoService.recalcularProjecao(travado, OrigemHistorico.USUARIO);
    }

    /** Admin: nova data final ou número de dias; motivo obrigatório; sem limite; recusado com pagamento vigente. */
    @Transactional
    public Usuario estenderTeste(Long usuarioId, LocalDate novaDataFim, Integer dias, String motivo, Long operadorId) {
        if (motivo == null || motivo.trim().length() < 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o motivo da extensão (pelo menos 5 caracteres).");
        }
        if (novaDataFim == null && (dias == null || dias <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe a nova data final ou o número de dias.");
        }
        Usuario usuario = usuarioRepository.travarPorId(usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));
        if (usuario.getPerfil() == Perfil.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A conta de administração não usa o teste.");
        }
        if (concessaoService.temPagamentoVigente(usuarioId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "O usuário tem um período pago vigente; o teste não pode ser estendido.");
        }
        LocalDateTime agora = agora();
        LocalDate ultimoDia = novaDataFim != null ? novaDataFim : agora.toLocalDate().plusDays(dias);
        LocalDateTime fim = ultimoDia.plusDays(1).atStartOfDay();
        if (!fim.isAfter(agora)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A nova data final precisa ser hoje ou depois.");
        }
        LocalDateTime acessoAnterior = usuario.getDataExpiracao();
        String motivoLimpo = motivo.trim();
        concessaoService.conceder(usuarioId, PlanoAssinatura.PREMIUM, OrigemConcessao.TRIAL, null,
                "TRIAL:admin:" + UUID.randomUUID(), agora, fim, operadorId, motivoLimpo);
        historicoService.registrar(usuarioId, AcaoHistoricoAssinatura.TESTE_ESTENDIDO, OrigemHistorico.ADMIN, h -> {
            h.setOperadorId(operadorId);
            h.setMotivo(motivoLimpo);
            h.setAcessoAteAnterior(acessoAnterior);
            h.setAcessoAteNovo(fim);
        });
        return concessaoService.recalcularProjecao(usuario, OrigemHistorico.ADMIN);
    }

    public record ResultadoMigracao(int testesAjustados, int testesReabertos, int prosConvertidos) {
    }

    @EventListener(ApplicationReadyEvent.class)
    public void migrarAoSubir() {
        if (pagamentoProperties.isMigracaoTeste120()) {
            ResultadoMigracao r = migrarTeste120();
            LOG.info("Migracao dos 120 dias: {} testes ajustados, {} reabertos, {} PROs manuais convertidos",
                    r.testesAjustados(), r.testesReabertos(), r.prosConvertidos());
        }
    }

    /** Idempotente (chave TRIAL:migracao120:u<ID>): rodar duas vezes dá o mesmo resultado e um único e-mail. */
    public ResultadoMigracao migrarTeste120() {
        int[] contagem = new int[3];
        List<Long> ids = usuarioRepository.buscarIdsPorPlano(List.of(PlanoAssinatura.TRIAL, PlanoAssinatura.PRO,
                PlanoAssinatura.PREMIUM, PlanoAssinatura.BASICO));
        for (Long id : ids) {
            try {
                Integer tipo = transactionTemplate.execute(status -> migrarUsuario(id));
                if (tipo != null) {
                    contagem[tipo]++;
                }
            } catch (RuntimeException e) {
                LOG.warn("Migracao dos 120 dias falhou para o usuario {}: {}", id, e.getMessage());
            }
        }
        return new ResultadoMigracao(contagem[0], contagem[1], contagem[2]);
    }

    /** Devolve 0 (teste ajustado), 1 (teste reaberto), 2 (PRO manual convertido) ou null (nada a fazer). */
    Integer migrarUsuario(Long usuarioId) {
        String chave = "TRIAL:migracao120:u" + usuarioId;
        if (concessaoRepository.findByChaveOrigem(chave).isPresent()) {
            return null;
        }
        Usuario u = usuarioRepository.travarPorId(usuarioId).orElse(null);
        if (u == null || u.getPerfil() == Perfil.ADMIN) {
            return null;
        }
        LocalDateTime agora = agora();
        LocalDateTime inicioTeste = u.getDataInicioAssinatura() != null ? u.getDataInicioAssinatura() : u.getDataCadastro();
        LocalDateTime limite = inicioTeste != null ? inicioTeste.plusDays(parametroService.buscarDiasTrial()) : null;
        boolean temAssinatura = assinaturaRepository.findFirstByUsuarioIdOrderByIdDesc(usuarioId).isPresent();

        Integer tipo = null;
        LocalDateTime inicio = null;
        LocalDateTime fim = null;
        String modeloEmail = null;
        if (u.getPlanoAssinatura() == PlanoAssinatura.TRIAL && u.getStatusPagamento() == StatusPagamento.TRIAL) {
            inicio = inicioTeste != null ? inicioTeste : agora;
            fim = PrazosAssinatura.maior(u.getDataExpiracao(), limite);
            tipo = 0;
        } else if (u.getPlanoAssinatura() == PlanoAssinatura.BASICO && u.getStatusPagamento() == StatusPagamento.EXPIRADO
                && !temAssinatura && limite != null && limite.isAfter(agora)) {
            inicio = agora;
            fim = limite;
            tipo = 1;
            modeloEmail = NotificacaoAssinaturaService.TESTE_REABERTO;
        } else if (u.getPlanoAssinatura() != null && u.getPlanoAssinatura().incluiPro()
                && u.getStatusPagamento() == StatusPagamento.PAGO && !temAssinatura) {
            inicio = agora;
            fim = agora.plusDays(parametroService.buscarDiasTrial());
            tipo = 2;
            modeloEmail = NotificacaoAssinaturaService.PRO_VIROU_TESTE;
        }
        if (tipo == null || fim == null || !fim.isAfter(agora)) {
            return null;
        }

        LocalDateTime acessoAnterior = u.getDataExpiracao();
        Optional<ConcessaoAcesso> concessao = concessaoService.conceder(usuarioId, PlanoAssinatura.PREMIUM,
                OrigemConcessao.TRIAL, null, chave, inicio, fim, null, "Migracao para o teste de 120 dias");
        if (concessao.isEmpty()) {
            return null;
        }
        LocalDateTime fimFinal = fim;
        historicoService.registrar(usuarioId, AcaoHistoricoAssinatura.MIGRACAO_TESTE, OrigemHistorico.MIGRACAO, h -> {
            h.setAcessoAteAnterior(acessoAnterior);
            h.setAcessoAteNovo(fimFinal);
        });
        if (modeloEmail != null) {
            operacaoService.enfileirar(TipoOperacaoPendente.ENVIAR_EMAIL, "EMAIL:MIGRACAO120:u" + usuarioId,
                    OperacaoPendenteService.Refs.de().usuario(usuarioId).param("modelo", modeloEmail)
                            .param("ate", fimFinal.minusSeconds(1).format(DATA_BR)));
        }
        concessaoService.recalcularProjecao(u, OrigemHistorico.MIGRACAO);
        return tipo;
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
