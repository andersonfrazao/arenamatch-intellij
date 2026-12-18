package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.AlterarVendaDTO;
import br.com.arenamatch.dto.IncluirPilotoVendaDTO;
import br.com.arenamatch.dto.LiberacaoVendaDTO;
import br.com.arenamatch.entity.ParametroSistema;
import br.com.arenamatch.entity.PilotoVenda;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.repository.ParametroSistemaRepository;
import br.com.arenamatch.repository.PilotoVendaRepository;
import br.com.arenamatch.repository.TimeRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Liberação gradual da venda do PRO (ARENA-119): chave "venda aberta para todos" em parametro_sistema e contas piloto
 * em piloto_venda, as duas alteradas pelo admin. Única fonte da regra "este usuário pode contratar agora?".
 * Fechar a venda nunca afeta quem já assina (webhook, renovação, cancelamento e reativação continuam).
 */
@Service
public class LiberacaoVendaService {

    private static final Logger LOG = LoggerFactory.getLogger(LiberacaoVendaService.class);
    public static final String PAGAMENTO_VENDA_HABILITADA = "PAGAMENTO_VENDA_HABILITADA";
    private static final int MAX_OBSERVACAO = 200;

    private final ParametroSistemaRepository parametroRepository;
    private final PilotoVendaRepository pilotoRepository;
    private final UsuarioRepository usuarioRepository;
    private final TimeRepository timeRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final PagamentoProperties properties;
    private final Clock clock;

    public LiberacaoVendaService(ParametroSistemaRepository parametroRepository, PilotoVendaRepository pilotoRepository,
                                 UsuarioRepository usuarioRepository, TimeRepository timeRepository,
                                 UsuarioAutenticadoService usuarioAutenticado, PagamentoProperties properties, Clock clock) {
        this.parametroRepository = parametroRepository;
        this.pilotoRepository = pilotoRepository;
        this.usuarioRepository = usuarioRepository;
        this.timeRepository = timeRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ regra

    public boolean isVendaDisponivelPara(Usuario usuario) {
        if (usuario == null || !isGatewayPronto()) {
            return false;
        }
        return isVendaHabilitada() || pilotoRepository.existsByUsuarioId(usuario.getId());
    }

    /** Para rotas que podem ser anônimas (ofertas): sem e-mail, só vale a venda aberta para todos. */
    public boolean isVendaDisponivelParaEmail(String email) {
        if (!isGatewayPronto()) {
            return false;
        }
        return isVendaHabilitada() || (email != null && !email.isBlank() && pilotoRepository.existsByEmailDoUsuario(email.trim()));
    }

    public boolean isVendaHabilitada() {
        return parametroRepository.findById(PAGAMENTO_VENDA_HABILITADA)
                .map(p -> "true".equalsIgnoreCase(p.getValor() == null ? "" : p.getValor().trim()))
                .orElse(false);
    }

    public boolean isGatewayPronto() {
        return motivoGatewayNaoPronto().isEmpty();
    }

    public Optional<String> motivoGatewayNaoPronto() {
        return Optional.ofNullable(properties.motivoGatewayNaoPronto());
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public LiberacaoVendaDTO situacao() {
        usuarioAutenticado.exigirAdmin();
        return montarSituacao();
    }

    @Transactional
    public LiberacaoVendaDTO alterarVenda(AlterarVendaDTO dto) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        boolean abrir = dto != null && dto.isVendaHabilitada();
        if (abrir) {
            exigirGatewayPronto();
        }
        ParametroSistema parametro = parametroRepository.findById(PAGAMENTO_VENDA_HABILITADA).orElseGet(() -> {
            ParametroSistema novo = new ParametroSistema();
            novo.setChave(PAGAMENTO_VENDA_HABILITADA);
            novo.setDescricao("Venda do PRO aberta para todos (true/false). Alterado em Admin > Assinaturas > Venda.");
            return novo;
        });
        parametro.setValor(String.valueOf(abrir));
        parametroRepository.save(parametro);
        LOG.info("Venda do PRO {} para todos pelo admin {}", abrir ? "aberta" : "fechada", admin.getId());
        return montarSituacao();
    }

    @Transactional
    public LiberacaoVendaDTO incluirPiloto(IncluirPilotoVendaDTO dto) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        if (dto == null || dto.getUsuarioId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha o usuário.");
        }
        exigirGatewayPronto();
        Usuario usuario = usuarioRepository.findById(dto.getUsuarioId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));
        if (usuario.getPerfil() == Perfil.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Conta ADMIN não contrata o PRO e não pode ser piloto.");
        }
        if (pilotoRepository.existsByUsuarioId(usuario.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este usuário já é piloto.");
        }
        String observacao = dto.getObservacao() == null ? null : dto.getObservacao().trim();
        if (observacao != null && observacao.length() > MAX_OBSERVACAO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A observação aceita até " + MAX_OBSERVACAO + " caracteres.");
        }
        PilotoVenda piloto = new PilotoVenda();
        piloto.setUsuarioId(usuario.getId());
        piloto.setIncluidoEm(LocalDateTime.now(clock));
        piloto.setIncluidoPor(admin.getId());
        piloto.setObservacao(observacao == null || observacao.isEmpty() ? null : observacao);
        pilotoRepository.save(piloto);
        LOG.info("Usuario {} incluido como piloto da venda pelo admin {}", usuario.getId(), admin.getId());
        return montarSituacao();
    }

    @Transactional
    public LiberacaoVendaDTO removerPiloto(Long usuarioId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        if (usuarioId == null || pilotoRepository.deleteByUsuarioId(usuarioId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Este usuário não está na lista de pilotos.");
        }
        LOG.info("Usuario {} removido dos pilotos da venda pelo admin {}", usuarioId, admin.getId());
        return montarSituacao();
    }

    // ------------------------------------------------------------------ apoio

    private void exigirGatewayPronto() {
        motivoGatewayNaoPronto().ifPresent(motivo -> {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, motivo);
        });
    }

    private LiberacaoVendaDTO montarSituacao() {
        LiberacaoVendaDTO dto = new LiberacaoVendaDTO();
        dto.setVendaHabilitada(isVendaHabilitada());
        dto.setGateway(properties.isGatewaySimulado() ? "Simulado (sem cobrança real)" : "Mercado Pago");
        dto.setAmbiente(properties.getMercadopago().getAmbiente().name());
        Optional<String> motivo = motivoGatewayNaoPronto();
        dto.setGatewayPronto(motivo.isEmpty());
        dto.setMotivoGatewayNaoPronto(motivo.orElse(null));

        var pilotos = pilotoRepository.findAllByOrderByIncluidoEmDesc();
        var ids = pilotos.stream()
                .flatMap(p -> p.getIncluidoPor() == null ? Stream.of(p.getUsuarioId())
                        : Stream.of(p.getUsuarioId(), p.getIncluidoPor()))
                .collect(Collectors.toSet());
        Map<Long, Usuario> usuarios = usuarioRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, Function.identity()));
        for (PilotoVenda p : pilotos) {
            Usuario u = usuarios.get(p.getUsuarioId());
            LiberacaoVendaDTO.Piloto item = new LiberacaoVendaDTO.Piloto();
            item.setUsuarioId(p.getUsuarioId());
            item.setNome(u == null ? "—" : u.getNome());
            item.setEmail(u == null ? "—" : u.getEmail());
            item.setTime(timeRepository.findByResponsavelId(p.getUsuarioId()).map(Time::getNome).orElse(null));
            item.setIncluidoEm(p.getIncluidoEm());
            Usuario por = p.getIncluidoPor() == null ? null : usuarios.get(p.getIncluidoPor());
            item.setIncluidoPor(por == null ? null : por.getNome());
            item.setObservacao(p.getObservacao());
            dto.getPilotos().add(item);
        }
        return dto;
    }
}
