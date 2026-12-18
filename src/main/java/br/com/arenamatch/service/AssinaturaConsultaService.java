package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.ArquivoDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.MinhaAssinaturaDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.OfertaPlanoDTO;
import br.com.arenamatch.dto.OfertasDTO;
import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura para a tela "Minha assinatura" e a página de planos (ARENA-114/115). */
@Service
public class AssinaturaConsultaService {

    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final AjustePagamentoRepository ajusteRepository;
    private final PedidoCancelamentoRepository pedidoRepository;
    private final ConcessaoAcessoRepository concessaoRepository;
    private final PlanoOfertaRepository ofertaRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final CancelamentoAssinaturaService cancelamentoService;
    private final NotaFiscalService notaFiscalService;
    private final CpfValidator cpfValidator;
    private final PagamentoProperties properties;
    private final LiberacaoVendaService liberacaoVenda;
    private final Clock clock;

    public AssinaturaConsultaService(AssinaturaRepository assinaturaRepository, CobrancaRepository cobrancaRepository,
                                     PagamentoRepository pagamentoRepository, AjustePagamentoRepository ajusteRepository,
                                     PedidoCancelamentoRepository pedidoRepository,
                                     ConcessaoAcessoRepository concessaoRepository, PlanoOfertaRepository ofertaRepository,
                                     UsuarioAutenticadoService usuarioAutenticado,
                                     CancelamentoAssinaturaService cancelamentoService, NotaFiscalService notaFiscalService,
                                     CpfValidator cpfValidator, PagamentoProperties properties,
                                     LiberacaoVendaService liberacaoVenda, Clock clock) {
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.ajusteRepository = ajusteRepository;
        this.pedidoRepository = pedidoRepository;
        this.concessaoRepository = concessaoRepository;
        this.ofertaRepository = ofertaRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.cancelamentoService = cancelamentoService;
        this.notaFiscalService = notaFiscalService;
        this.cpfValidator = cpfValidator;
        this.properties = properties;
        this.liberacaoVenda = liberacaoVenda;
        this.clock = clock;
    }

    /** Rota pública: preços vêm do banco; vendaDisponivel considera o usuário do JWT, se houver. */
    @Transactional(readOnly = true)
    public OfertasDTO ofertas() {
        OfertasDTO dto = new OfertasDTO();
        for (PlanoOferta o : ofertaRepository.findByDisponivelVendaTrueOrderByPlanoAscPeriodicidadeAsc()) {
            OfertaPlanoDTO item = new OfertaPlanoDTO();
            item.setId(o.getId());
            item.setPlano(o.getPlano());
            item.setPeriodicidade(o.getPeriodicidade());
            item.setValor(o.getValor());
            item.setMoeda(o.getMoeda());
            dto.getOfertas().add(item);
        }
        dto.setVendaDisponivel(!dto.getOfertas().isEmpty() && liberacaoVenda.isVendaDisponivelParaEmail(usuarioAutenticado.emailOpcional()));
        return dto;
    }

    @Transactional(readOnly = true)
    public MinhaAssinaturaDTO minha() {
        Usuario u = usuarioAutenticado.exigirUsuario();
        LocalDateTime agora = LocalDateTime.now(clock);
        MinhaAssinaturaDTO dto = new MinhaAssinaturaDTO();
        dto.setPlanoAssinatura(u.getPlanoAssinatura());
        dto.setStatusPagamento(u.getStatusPagamento());
        dto.setAcessoAte(u.getDataExpiracao());
        dto.setOrigemAcesso(origemAcesso(u, agora));
        dto.setVendaDisponivel(liberacaoVenda.isVendaDisponivelPara(u));
        dto.setCpfCadastrado(cpfValidator.isValido(u.getCpf()));
        dto.setEmailSugerido(u.getEmail());
        dto.setVersaoTermos(properties.getVersaoTermos());
        dto.setSimulador(properties.isGatewaySimulado());
        if (!properties.isGatewaySimulado()) {
            dto.setChavePublicaCartao(properties.getMercadopago().getPublicKey());
        }
        ofertaRepository.findFirstByPlanoAndPeriodicidadeAndDisponivelVendaTrue(PlanoAssinatura.PRO, Periodicidade.MENSAL)
                .ifPresent(o -> dto.setValorMensal(o.getValor()));

        Optional<Assinatura> vigente = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(u.getId(), EstadoAssinatura.VIGENTES);
        Optional<Assinatura> pendente = assinaturaRepository.findFirstByUsuarioIdAndEstado(u.getId(), EstadoAssinatura.PENDENTE);

        vigente.ifPresent(a -> {
            dto.setAssinaturaId(a.getId());
            dto.setEstado(a.getEstado());
            dto.setModalidade(a.getModalidade());
            dto.setInicioEm(a.getInicioEm());
            dto.setPagoAte(a.getPagoAte());
            dto.setProximaCobrancaEm(a.getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO ? null : a.getProximaCobrancaEm());
            if (a.getEstado() == EstadoAssinatura.EM_ATRASO) {
                concessaoRepository.findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(u.getId(), OrigemConcessao.TOLERANCIA, agora)
                        .stream().map(ConcessaoAcesso::getFimEm).max(Comparator.naturalOrder()).ifPresent(dto::setToleranciaAte);
            }
            CancelamentoAssinaturaService.Arrependimento arr = cancelamentoService.avaliarArrependimento(a);
            dto.setPodeArrepender(arr.elegivel());
            if (arr.elegivel()) {
                dto.setPrazoArrependimento(arr.prazo());
                dto.setValorArrependimento(arr.pagamento().getValor().subtract(ajusteRepository.somarDevolucoes(arr.pagamento().getId())));
            }
            dto.setPodeCancelar(a.getEstado() == EstadoAssinatura.ATIVA || a.getEstado() == EstadoAssinatura.EM_ATRASO);
            dto.setPodeReativar(a.getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO);
            dto.setPodePagarProximoPeriodo(a.getModalidade() == ModalidadeAssinatura.PIX_MENSAL
                    && (a.getEstado() == EstadoAssinatura.ATIVA || a.getEstado() == EstadoAssinatura.EM_ATRASO));
            pedidoRepository.findFirstByAssinaturaIdAndTipoAndEstadoNot(a.getId(), TipoPedidoCancelamento.FIM_RENOVACAO,
                    EstadoPedidoCancelamento.REVERTIDO).ifPresent(p -> {
                        dto.setProtocoloCancelamento(p.getProtocolo());
                        dto.setCancelamentoEmProcessamento(p.getEstado() != EstadoPedidoCancelamento.CONCLUIDO);
                    });
        });

        pendente.ifPresent(p -> {
            boolean linkValido = p.getCheckoutUrl() != null && p.getCheckoutExpiraEm() != null && p.getCheckoutExpiraEm().isAfter(agora);
            dto.setPodeRetomarCheckout(linkValido);
            dto.setCheckoutPendenteUrl(linkValido ? p.getCheckoutUrl() : null);
        });

        // Arrependimento em andamento (a assinatura já está DESFEITA): mostra o protocolo e a devolução.
        pedidoRepository.findByUsuarioIdOrderByRecebidoEmDesc(u.getId()).stream()
                .filter(p -> p.getTipo() == TipoPedidoCancelamento.ARREPENDIMENTO)
                .findFirst()
                .ifPresent(p -> {
                    dto.setProtocoloArrependimento(p.getProtocolo());
                    dto.setDevolucaoEmProcessamento(p.getEstado() == EstadoPedidoCancelamento.RECEBIDO
                            || p.getEstado() == EstadoPedidoCancelamento.PROCESSANDO);
                });

        boolean podeAssinar = vigente.isEmpty() || vigente.get().getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO;
        dto.setPodeAssinar(podeAssinar && vigente.isEmpty() && dto.isVendaDisponivel() && u.getPerfil() != br.com.arenamatch.enums.Perfil.ADMIN);
        return dto;
    }

    /** Histórico de cobranças do usuário (mais recentes primeiro), sem as que nunca foram pagas nem venceram. */
    @Transactional(readOnly = true)
    public List<CobrancaResumoDTO> cobrancas() {
        Usuario u = usuarioAutenticado.exigirUsuario();
        Map<Long, Assinatura> assinaturas = assinaturaRepository.findByUsuarioIdOrderByIdDesc(u.getId()).stream()
                .collect(Collectors.toMap(Assinatura::getId, Function.identity()));
        if (assinaturas.isEmpty()) {
            return List.of();
        }
        List<Cobranca> cobrancas = cobrancaRepository.findByAssinaturaIdInOrderByIdDesc(assinaturas.keySet());
        Map<Long, List<Pagamento>> pagamentos = pagamentoRepository.findByCobrancaIdIn(cobrancas.stream().map(Cobranca::getId).toList())
                .stream().collect(Collectors.groupingBy(Pagamento::getCobrancaId));
        List<Long> pagamentoIds = pagamentos.values().stream().flatMap(List::stream).map(Pagamento::getId).toList();
        Map<Long, List<AjustePagamento>> ajustes = pagamentoIds.isEmpty() ? Map.of()
                : ajusteRepository.findByPagamentoIdIn(pagamentoIds).stream().collect(Collectors.groupingBy(AjustePagamento::getPagamentoId));
        List<CobrancaResumoDTO> lista = new ArrayList<>();
        for (Cobranca c : cobrancas) {
            List<Pagamento> ps = pagamentos.getOrDefault(c.getId(), List.of());
            boolean relevante = c.getEstado() != EstadoCobranca.ABERTA && c.getEstado() != EstadoCobranca.CANCELADA || !ps.isEmpty();
            if (!relevante) {
                continue;
            }
            Assinatura a = assinaturas.get(c.getAssinaturaId());
            CobrancaResumoDTO dto = new CobrancaResumoDTO();
            dto.setId(c.getId());
            dto.setAssinaturaId(c.getAssinaturaId());
            dto.setSequencia(c.getSequencia());
            dto.setModalidade(a != null ? a.getModalidade() : null);
            dto.setInicioPeriodo(c.getInicioPeriodo());
            dto.setFimPeriodo(c.getFimPeriodo());
            dto.setVenceEm(c.getVenceEm());
            dto.setValor(c.getValor());
            dto.setEstado(c.getEstado());
            Pagamento principal = ps.stream().filter(p -> p.getEstado() == EstadoPagamento.APROVADO).findFirst()
                    .orElse(ps.isEmpty() ? null : ps.get(ps.size() - 1));
            if (principal != null) {
                dto.setPagamentoEstado(principal.getEstado());
                dto.setMeio(principal.getMeio());
                dto.setAprovadoEm(principal.getAprovadoEm());
                ajustes.getOrDefault(principal.getId(), List.of()).stream()
                        .filter(x -> x.getEstado() != EstadoAjustePagamento.REVERTIDO)
                        .findFirst()
                        .ifPresent(x -> dto.setDevolucao(x.getEstado() == EstadoAjustePagamento.CONFIRMADO
                                ? "Devolvido R$ " + ProcessamentoPagamentoService.formatarValor(x.getValor())
                                : "Devolução em andamento"));
            }
            lista.add(dto);
        }
        return lista;
    }

    @Transactional(readOnly = true)
    public List<NotaFiscalResumoDTO> notasFiscais() {
        Usuario u = usuarioAutenticado.exigirUsuario();
        return notaFiscalService.listarDoUsuario(u.getId());
    }

    @Transactional(readOnly = true)
    public ArquivoDTO documentoNota(Long notaId, TipoDocumentoNotaFiscal tipo) {
        Usuario u = usuarioAutenticado.exigirUsuario();
        NotaFiscalDocumento d = notaFiscalService.documentoDoUsuario(notaId, tipo, u.getId());
        return new ArquivoDTO(d.getNomeArquivo(), d.getContentType(), d.getConteudo());
    }

    private String origemAcesso(Usuario u, LocalDateTime agora) {
        List<ConcessaoAcesso> ativas = concessaoRepository.findByUsuarioIdAndRevogadaEmIsNullOrderByInicioEmAsc(u.getId()).stream()
                .filter(c -> c.cobre(agora)).toList();
        if (ativas.stream().anyMatch(c -> c.getOrigem() == OrigemConcessao.PAGAMENTO)) {
            return "PAGAMENTO";
        }
        if (ativas.stream().anyMatch(c -> c.getOrigem() == OrigemConcessao.TOLERANCIA)) {
            return "TOLERANCIA";
        }
        if (ativas.stream().anyMatch(c -> c.getOrigem() == OrigemConcessao.TRIAL)) {
            return "TESTE";
        }
        // Teste anterior à ARENA-112 (sem período em concessao_acesso até a migração de 120 dias): vale a projeção.
        if (u.getPlanoAssinatura() == PlanoAssinatura.TRIAL && u.getStatusPagamento() == StatusPagamento.TRIAL
                && u.getDataExpiracao() != null && u.getDataExpiracao().isAfter(agora)) {
            return "TESTE";
        }
        return "NENHUM";
    }

    /** Usado pelo admin para listar pedidos de cancelamento de um usuário. */
    List<PedidoCancelamento> pedidos(Long usuarioId) {
        return pedidoRepository.findByUsuarioIdOrderByRecebidoEmDesc(usuarioId);
    }
}
