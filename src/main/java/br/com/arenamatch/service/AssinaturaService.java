package br.com.arenamatch.service;

import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Único ponto de decisão de acesso (CLAUDE.md). Lê a projeção gravada em usuario, mas sempre confere a data:
 * se o job de vigência atrasar, o acesso acaba na hora certa (ARENA-112).
 */
@Service
public class AssinaturaService {

    private final UsuarioRepository usuarioRepository;
    private final ConcessaoAcessoService concessaoAcessoService;
    private final Clock clock;

    @Autowired
    public AssinaturaService(UsuarioRepository usuarioRepository, ConcessaoAcessoService concessaoAcessoService, Clock clock) {
        this.usuarioRepository = usuarioRepository;
        this.concessaoAcessoService = concessaoAcessoService;
        this.clock = clock;
    }

    /** Uso em testes que não montam as concessões: o vencimento do teste cai para o Básico como antes. */
    public AssinaturaService(UsuarioRepository usuarioRepository) {
        this(usuarioRepository, null, Clock.systemDefaultZone());
    }

    /** Chamado no login: uma projeção vencida é recalculada na hora, sem esperar o job. */
    @Transactional
    public Usuario atualizarTrialExpirado(Usuario usuario) {
        if (usuario.getPlanoAssinatura() == null) {
            sincronizarPlanoPeloPagamento(usuario);
        }

        boolean vencida = usuario.getPlanoAssinatura() != PlanoAssinatura.BASICO
                && usuario.getDataExpiracao() != null
                && !agora().isBefore(usuario.getDataExpiracao());
        if (!vencida) {
            return usuario;
        }

        if (concessaoAcessoService != null && usuario.getId() != null) {
            Usuario travado = usuarioRepository.travarPorId(usuario.getId()).orElse(usuario);
            return concessaoAcessoService.recalcularProjecao(travado, OrigemHistorico.JOB);
        }

        if (usuario.getPlanoAssinatura() == PlanoAssinatura.TRIAL) {
            usuario.setPlanoAssinatura(PlanoAssinatura.BASICO);
            usuario.setStatusPagamento(StatusPagamento.EXPIRADO);
            return usuarioRepository.save(usuario);
        }
        return usuario;
    }

    /** PRO: teste válido, ou plano pago (PRO/PREMIUM) em dia ou na tolerância, sempre com data futura. */
    public boolean temAcessoCompleto(Usuario usuario) {
        if (usuario == null) {
            return false;
        }
        return trialValido(usuario) || pagoValido(usuario);
    }

    /** PREMIUM: plano PREMIUM pago, ou o teste (que libera PRO e PREMIUM). */
    public boolean temAcessoPremium(Usuario usuario) {
        if (usuario == null) {
            return false;
        }
        return trialValido(usuario) || (usuario.getPlanoAssinatura() == PlanoAssinatura.PREMIUM && pagoValido(usuario));
    }

    public void validarAcessoCompleto(Usuario usuario) {
        usuario = atualizarTrialExpirado(usuario);
        if (!temAcessoCompleto(usuario)) {
            throw new RuntimeException("Recurso disponivel no plano PRO.");
        }
    }

    private boolean trialValido(Usuario usuario) {
        return usuario.getPlanoAssinatura() == PlanoAssinatura.TRIAL
                && usuario.getStatusPagamento() == StatusPagamento.TRIAL
                && dataFutura(usuario.getDataExpiracao());
    }

    private boolean pagoValido(Usuario usuario) {
        return usuario.getPlanoAssinatura() != null && usuario.getPlanoAssinatura().incluiPro()
                && (usuario.getStatusPagamento() == StatusPagamento.PAGO
                    || usuario.getStatusPagamento() == StatusPagamento.ATRASADO)
                && dataFutura(usuario.getDataExpiracao());
    }

    private boolean dataFutura(LocalDateTime data) {
        return data != null && agora().isBefore(data);
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }

    private void sincronizarPlanoPeloPagamento(Usuario usuario) {
        if (usuario.getStatusPagamento() == StatusPagamento.PAGO) {
            usuario.setPlanoAssinatura(PlanoAssinatura.PRO);
        } else if (usuario.getStatusPagamento() == StatusPagamento.TRIAL) {
            usuario.setPlanoAssinatura(PlanoAssinatura.TRIAL);
        } else {
            usuario.setPlanoAssinatura(PlanoAssinatura.BASICO);
        }
    }
}
