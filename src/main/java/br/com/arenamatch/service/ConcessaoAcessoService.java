package br.com.arenamatch.service;

import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O acesso vem de concessões (ARENA-112). recalcularProjecao é o ÚNICO método que grava plano, status e data
 * de expiração em usuario; chame-o sempre com o usuário travado (UsuarioRepository.travarPorId).
 */
@Service
public class ConcessaoAcessoService {

    private final ConcessaoAcessoRepository concessaoRepository;
    private final AssinaturaRepository assinaturaRepository;
    private final UsuarioRepository usuarioRepository;
    private final HistoricoAssinaturaService historicoService;
    private final Clock clock;

    public ConcessaoAcessoService(ConcessaoAcessoRepository concessaoRepository, AssinaturaRepository assinaturaRepository,
                                  UsuarioRepository usuarioRepository, HistoricoAssinaturaService historicoService,
                                  Clock clock) {
        this.concessaoRepository = concessaoRepository;
        this.assinaturaRepository = assinaturaRepository;
        this.usuarioRepository = usuarioRepository;
        this.historicoService = historicoService;
        this.clock = clock;
    }

    /** Idempotente pela chave de origem: reprocessar devolve a concessão existente. */
    @Transactional
    public Optional<ConcessaoAcesso> conceder(Long usuarioId, PlanoAssinatura plano, OrigemConcessao origem, Long cobrancaId,
                                              String chaveOrigem, LocalDateTime inicio, LocalDateTime fim,
                                              Long operadorId, String motivo) {
        Optional<ConcessaoAcesso> existente = concessaoRepository.findByChaveOrigem(chaveOrigem);
        if (existente.isPresent()) {
            return existente;
        }
        if (fim == null || inicio == null || !fim.isAfter(inicio)) {
            return Optional.empty();
        }
        ConcessaoAcesso c = new ConcessaoAcesso();
        c.setUsuarioId(usuarioId);
        c.setPlano(plano);
        c.setOrigem(origem);
        c.setCobrancaId(cobrancaId);
        c.setChaveOrigem(chaveOrigem);
        c.setInicioEm(inicio);
        c.setFimEm(fim);
        c.setOperadorId(operadorId);
        c.setMotivo(motivo);
        c.setCriadoEm(agora());
        return Optional.of(concessaoRepository.save(c));
    }

    @Transactional
    public void revogar(ConcessaoAcesso concessao, String motivo) {
        if (concessao.getRevogadaEm() == null) {
            concessao.setRevogadaEm(agora());
            concessao.setMotivoRevogacao(motivo);
            concessaoRepository.save(concessao);
        }
    }

    @Transactional
    public void revogarDaCobranca(Long cobrancaId, OrigemConcessao origem, String motivo) {
        concessaoRepository.findByCobrancaIdAndRevogadaEmIsNull(cobrancaId).stream()
                .filter(c -> origem == null || c.getOrigem() == origem)
                .forEach(c -> revogar(c, motivo));
    }

    @Transactional
    public void revogarTestesVigentes(Long usuarioId, String motivo) {
        concessaoRepository.findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(usuarioId, OrigemConcessao.TRIAL, agora())
                .forEach(c -> revogar(c, motivo));
    }

    public boolean temPagamentoVigente(Long usuarioId) {
        return !concessaoRepository.findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(
                usuarioId, OrigemConcessao.PAGAMENTO, agora()).isEmpty();
    }

    /** Recalcula plano, status e data de expiração a partir das concessões (seção 4 do detalhamento). */
    @Transactional
    public Usuario recalcularProjecao(Usuario usuario, OrigemHistorico origem) {
        LocalDateTime agora = agora();
        if (acessoLegadoSemConcessao(usuario, agora)) {
            return usuario;
        }
        Projecao projecao = calcular(usuario.getId(), agora);

        PlanoAssinatura planoAnterior = usuario.getPlanoAssinatura();
        LocalDateTime acessoAnterior = usuario.getDataExpiracao();
        boolean mudou = planoAnterior != projecao.plano()
                || usuario.getStatusPagamento() != projecao.status()
                || !Objects.equals(acessoAnterior, projecao.dataExpiracao());
        if (!mudou) {
            return usuario;
        }

        usuario.setPlanoAssinatura(projecao.plano());
        usuario.setStatusPagamento(projecao.status());
        usuario.setDataExpiracao(projecao.dataExpiracao());
        Usuario salvo = usuarioRepository.save(usuario);

        if (planoAnterior != projecao.plano()) {
            boolean perdeuAcesso = projecao.plano() == PlanoAssinatura.BASICO;
            historicoService.registrar(usuario.getId(),
                    perdeuAcesso ? AcaoHistoricoAssinatura.DOWNGRADE : AcaoHistoricoAssinatura.UPGRADE, origem, h -> {
                        h.setPlanoAnterior(planoAnterior != null ? planoAnterior.name() : null);
                        h.setPlanoNovo(projecao.plano().name());
                        h.setAcessoAteAnterior(acessoAnterior);
                        h.setAcessoAteNovo(projecao.dataExpiracao());
                    });
        }
        return salvo;
    }

    /**
     * Conta de antes da ARENA-112 que ainda não passou pela migração dos 120 dias: sem nenhum período registrado,
     * o acesso vem da projeção antiga (teste, ou PRO dado à mão). Enquanto ela valer, o recálculo não a apaga;
     * depois de vencida, o cálculo normal leva ao Básico. Assim, um evento de pagamento pendente não derruba o teste.
     */
    boolean acessoLegadoSemConcessao(Usuario u, LocalDateTime agora) {
        if (u.getId() == null || u.getDataExpiracao() == null || !u.getDataExpiracao().isAfter(agora)) {
            return false;
        }
        boolean testeLegado = u.getPlanoAssinatura() == PlanoAssinatura.TRIAL && u.getStatusPagamento() == StatusPagamento.TRIAL;
        boolean proLegado = u.getPlanoAssinatura() != null && u.getPlanoAssinatura().incluiPro()
                && u.getStatusPagamento() == StatusPagamento.PAGO;
        return (testeLegado || proLegado) && concessaoRepository.findByUsuarioIdOrderByInicioEmDesc(u.getId()).isEmpty();
    }

    /** Resultado do cálculo, sem gravar (usado também pelos testes). */
    public record Projecao(PlanoAssinatura plano, StatusPagamento status, LocalDateTime dataExpiracao) {
    }

    public Projecao calcular(Long usuarioId, LocalDateTime agora) {
        List<ConcessaoAcesso> ativas = concessaoRepository.findByUsuarioIdAndRevogadaEmIsNullOrderByInicioEmAsc(usuarioId)
                .stream().filter(c -> c.getFimEm().isAfter(agora)).toList();
        List<ConcessaoAcesso> valendoAgora = ativas.stream().filter(c -> c.cobre(agora)).toList();
        boolean emAtraso = assinaturaRepository.findFirstByUsuarioIdAndEstado(usuarioId, EstadoAssinatura.EM_ATRASO).isPresent();

        if (!valendoAgora.isEmpty()) {
            OrigemConcessao origem = valendoAgora.stream().map(ConcessaoAcesso::getOrigem)
                    .min(Comparator.comparingInt(ConcessaoAcessoService::prioridade)).orElseThrow();
            List<ConcessaoAcesso> mesmaOrigem = ativas.stream().filter(c -> c.getOrigem() == origem).toList();
            LocalDateTime fim = fimContinuo(mesmaOrigem, agora);
            return switch (origem) {
                case PAGAMENTO -> new Projecao(maiorPlano(valendoAgora, origem), StatusPagamento.PAGO, fim);
                // Enquanto o gateway cobra a renovação, a tolerância não muda a tela; só EM_ATRASO mostra "regularize".
                case TOLERANCIA -> new Projecao(maiorPlano(valendoAgora, origem),
                        emAtraso ? StatusPagamento.ATRASADO : StatusPagamento.PAGO, fim);
                case TRIAL -> new Projecao(PlanoAssinatura.TRIAL, StatusPagamento.TRIAL, fim);
            };
        }

        StatusPagamento status;
        if (emAtraso) {
            status = StatusPagamento.ATRASADO;
        } else {
            Optional<ConcessaoAcesso> ultima = concessaoRepository.findByUsuarioIdOrderByInicioEmDesc(usuarioId).stream()
                    .max(Comparator.comparing(ConcessaoAcesso::getFimEm));
            boolean ultimaFoiTeste = ultima.map(c -> c.getOrigem() == OrigemConcessao.TRIAL).orElse(true);
            status = ultimaFoiTeste ? StatusPagamento.EXPIRADO : StatusPagamento.CANCELADO;
        }
        return new Projecao(PlanoAssinatura.BASICO, status, null);
    }

    static int prioridade(OrigemConcessao origem) {
        return switch (origem) {
            case PAGAMENTO -> 0;
            case TOLERANCIA -> 1;
            case TRIAL -> 2;
        };
    }

    /** Junta as concessões que se encostam ou se sobrepõem a partir de agora e devolve o fim contínuo. */
    static LocalDateTime fimContinuo(List<ConcessaoAcesso> concessoes, LocalDateTime agora) {
        LocalDateTime fim = agora;
        boolean avancou = true;
        while (avancou) {
            avancou = false;
            for (ConcessaoAcesso c : concessoes) {
                if (!c.getInicioEm().isAfter(fim) && c.getFimEm().isAfter(fim)) {
                    fim = c.getFimEm();
                    avancou = true;
                }
            }
        }
        return fim;
    }

    private static PlanoAssinatura maiorPlano(List<ConcessaoAcesso> concessoes, OrigemConcessao origem) {
        boolean premium = concessoes.stream().anyMatch(c -> c.getOrigem() == origem && c.getPlano() == PlanoAssinatura.PREMIUM);
        return premium ? PlanoAssinatura.PREMIUM : PlanoAssinatura.PRO;
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
