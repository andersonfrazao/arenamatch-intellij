package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.PixDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.OrigemAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.TipoCobranca;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Contratação do PRO mensal (ARENA-113 cartão, ARENA-116 Pix), retorno do checkout e pagamento do próximo período.
 * A intenção é gravada antes da chamada externa (T1), o gateway é chamado fora da transação e o link é gravado
 * depois (T2). Duplo clique ou segundo aparelho devolve o mesmo link.
 */
@Service
public class ContratacaoAssinaturaService {

    private static final Logger LOG = LoggerFactory.getLogger(ContratacaoAssinaturaService.class);
    private static final long SEGUNDOS_ENTRE_SINCRONIZACOES = 5;
    /** Recusa do cartão (ex.: CC_VAL_433). Em produção, quem tem conta no Mercado Pago precisa usar o e-mail dela. */
    static final String MENSAGEM_CARTAO_RECUSADO = "O Mercado Pago não aprovou o cartão. Confira os dados do cartão e o "
            + "e-mail: se você tem conta no Mercado Pago ou no Mercado Livre, use o e-mail dela. Você também pode pagar com Pix.";

    private final GatewayPagamento gateway;
    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final PlanoOfertaRepository ofertaRepository;
    private final UsuarioRepository usuarioRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final ProcessamentoPagamentoService processamento;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final ParametroSistemaService parametroService;
    private final CpfValidator cpfValidator;
    private final PagamentoProperties properties;
    private final LiberacaoVendaService liberacaoVenda;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public ContratacaoAssinaturaService(GatewayPagamento gateway, AssinaturaRepository assinaturaRepository,
                                        CobrancaRepository cobrancaRepository, PagamentoRepository pagamentoRepository,
                                        PlanoOfertaRepository ofertaRepository, UsuarioRepository usuarioRepository,
                                        UsuarioAutenticadoService usuarioAutenticado,
                                        ProcessamentoPagamentoService processamento,
                                        HistoricoAssinaturaService historicoService,
                                        OperacaoPendenteService operacaoService, ParametroSistemaService parametroService,
                                        CpfValidator cpfValidator, PagamentoProperties properties,
                                        LiberacaoVendaService liberacaoVenda,
                                        TransactionTemplate transactionTemplate, Clock clock) {
        this.gateway = gateway;
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.ofertaRepository = ofertaRepository;
        this.usuarioRepository = usuarioRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.processamento = processamento;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.parametroService = parametroService;
        this.cpfValidator = cpfValidator;
        this.properties = properties;
        this.liberacaoVenda = liberacaoVenda;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Resultado da T1: ou um link já existente, ou a intenção gravada para chamar o gateway. */
    private record Intencao(CheckoutDTO existente, Long assinaturaId, Long cobrancaId, ModalidadeAssinatura modalidade,
                            String referencia, String referenciaCobranca, LocalDateTime inicioRecorrencia,
                            LocalDateTime expiraEm, java.math.BigDecimal valor) {
    }

    /** POST /api/assinaturas. Também é a reativação do cartão (origem REATIVACAO, 1ª cobrança em pago_ate). */
    public CheckoutDTO contratar(ContratacaoDTO dto) {
        Usuario usuario = usuarioAutenticado.exigirUsuario();
        ModalidadeAssinatura modalidade = dto.getModalidade() != null ? dto.getModalidade() : ModalidadeAssinatura.CARTAO_RECORRENTE;
        if (modalidade == ModalidadeAssinatura.ANUAL) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O plano anual ainda não está disponível.");
        }
        Optional<Assinatura> agendada = assinaturaRepository.findFirstByUsuarioIdAndEstado(usuario.getId(),
                EstadoAssinatura.CANCELAMENTO_AGENDADO);
        // Desligar a venda não impede quem já assina de reativar.
        if (!liberacaoVenda.isVendaDisponivelPara(usuario) && agendada.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A assinatura do PRO ainda não está disponível.");
        }
        if (!dto.isAceiteTermos()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Para assinar, aceite os termos de uso e a política de privacidade.");
        }
        String emailPagador = dto.getEmailPagador() != null && !dto.getEmailPagador().isBlank()
                ? dto.getEmailPagador().trim() : usuario.getEmail();
        if (modalidade == ModalidadeAssinatura.CARTAO_RECORRENTE) {
            if (!emailPagador.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe um e-mail válido para o pagamento.");
            }
            // ARENA-122: o cartão é digitado no formulário do Mercado Pago, que devolve um token de uso único.
            if (dto.getTokenCartao() == null || dto.getTokenCartao().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Preencha os dados do cartão.");
            }
        }

        Intencao intencao = transactionTemplate.execute(status -> registrarIntencao(usuario.getId(), modalidade, dto));
        if (intencao.existente() != null) {
            return intencao.existente();
        }
        return abrirCheckout(intencao, emailPagador, dto.getTokenCartao());
    }

    private Intencao registrarIntencao(Long usuarioId, ModalidadeAssinatura modalidade, ContratacaoDTO dto) {
        Usuario usuario = usuarioRepository.travarPorId(usuarioId).orElseThrow();
        garantirCpf(usuario, dto.getCpf());
        LocalDateTime agora = agora();

        Optional<Assinatura> pendente = assinaturaRepository.findFirstByUsuarioIdAndEstado(usuarioId, EstadoAssinatura.PENDENTE);
        if (pendente.isPresent()) {
            Assinatura p = pendente.get();
            if (cartaoJaEnviado(p, agora)) {
                // O contrato do cartão já existe no Mercado Pago: nunca abrir um segundo (seria cobrança dupla). O
                // cliente volta para a página que acompanha a confirmação.
                return new Intencao(new CheckoutDTO(retornoInterno(p.getReferencia().toString()), p.getReferencia().toString()),
                        null, null, null, null, null, null, null, null);
            }
            if (cartaoEmEnvio(p, agora)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Estamos processando o seu pagamento no cartão. Aguarde alguns instantes.");
            }
            boolean linkValido = p.getCheckoutUrl() != null && p.getCheckoutExpiraEm() != null
                    && p.getCheckoutExpiraEm().isAfter(agora);
            if (linkValido && p.getModalidade() == modalidade) {
                return new Intencao(new CheckoutDTO(p.getCheckoutUrl(), p.getReferencia().toString()),
                        null, null, null, null, null, null, null, null);
            }
            // Outra modalidade ou link vencido: a contratação anterior expira (o contrato pendente é cancelado depois).
            processamento.expirar(p, OrigemHistorico.USUARIO);
            if (p.isCartao() && p.getContratoExterno() != null) {
                operacaoService.enfileirar(TipoOperacaoPendente.EXPIRAR_CHECKOUT, "EXPIRAR:assinatura:" + p.getId(),
                        OperacaoPendenteService.Refs.de().usuario(usuarioId).assinatura(p.getId()));
            }
            assinaturaRepository.flush();
        }

        Optional<Assinatura> vigente = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuarioId, EstadoAssinatura.VIGENTES);
        OrigemAssinatura origem = OrigemAssinatura.NOVA;
        LocalDateTime inicioRecorrencia = null;
        if (vigente.isPresent()) {
            Assinatura v = vigente.get();
            if (v.getEstado() != EstadoAssinatura.CANCELAMENTO_AGENDADO) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Você já tem uma assinatura PRO ativa.");
            }
            origem = OrigemAssinatura.REATIVACAO;
            if (modalidade == ModalidadeAssinatura.CARTAO_RECORRENTE && v.getPagoAte() != null && v.getPagoAte().isAfter(agora)) {
                inicioRecorrencia = v.getPagoAte();
            }
        }

        PlanoOferta oferta = ofertaRepository.findFirstByPlanoAndPeriodicidadeAndDisponivelVendaTrue(PlanoAssinatura.PRO,
                Periodicidade.MENSAL).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Nenhuma oferta do PRO mensal está à venda."));

        Assinatura a = new Assinatura();
        a.setUsuarioId(usuarioId);
        a.setOfertaId(oferta.getId());
        a.setModalidade(modalidade);
        a.setOrigem(origem);
        a.setEstado(EstadoAssinatura.PENDENTE);
        a.setReferencia(UUID.randomUUID());
        a.setContaRecebedora(gateway.contaRecebedora());
        a.setAmbiente(gateway.ambiente());
        a.setAceiteTermosEm(agora);
        a.setVersaoTermos(dto.getVersaoTermos() != null && !dto.getVersaoTermos().isBlank()
                ? dto.getVersaoTermos() : properties.getVersaoTermos());
        a.setCheckoutExpiraEm(agora.plusHours(parametroService.buscarHorasExpiracaoCheckout()));
        a = assinaturaRepository.save(a);

        Cobranca c = new Cobranca();
        c.setAssinaturaId(a.getId());
        c.setOfertaId(oferta.getId());
        c.setReferencia(UUID.randomUUID());
        c.setTipo(TipoCobranca.CICLO);
        c.setSequencia(1);
        c.setValor(oferta.getValor());
        c.setMoeda(oferta.getMoeda());
        c.setEstado(EstadoCobranca.ABERTA);
        c.setVenceEm(agora);
        c = cobrancaRepository.save(c);

        Assinatura salva = a;
        Cobranca cobranca = c;
        OrigemAssinatura origemFinal = origem;
        historicoService.registrar(usuarioId, AcaoHistoricoAssinatura.CONTRATACAO_INICIADA, OrigemHistorico.USUARIO, h -> {
            h.setAssinaturaId(salva.getId());
            h.setCobrancaId(cobranca.getId());
            h.setEstadoNovo(EstadoAssinatura.PENDENTE.name());
            h.setMotivo(modalidade.name() + " / " + origemFinal.name());
        });
        return new Intencao(null, salva.getId(), cobranca.getId(), modalidade, salva.getReferencia().toString(),
                cobranca.getReferencia().toString(), inicioRecorrencia, salva.getCheckoutExpiraEm(), oferta.getValor());
    }

    /**
     * ARENA-122: no cartão, o contrato já nasce autorizado com o token do formulário do Mercado Pago (sem
     * redirecionar). O cliente vai para a página de retorno, que acompanha a confirmação; o acesso continua sendo
     * liberado só pelo pagamento confirmado (webhook ou sincronização).
     */
    private CheckoutDTO abrirCheckout(Intencao i, String emailPagador, String tokenCartao) {
        String retorno = properties.getRetornoUrlEfetiva() + "?ref=" + i.referencia();
        try {
            if (i.modalidade() == ModalidadeAssinatura.CARTAO_RECORRENTE) {
                GatewayPagamento.Contrato contrato = gateway.criarContratoRecorrente(new GatewayPagamento.NovoContrato(
                        i.referencia(), "Arena Match PRO mensal", emailPagador, i.valor(), "BRL", i.inicioRecorrencia(),
                        retorno, properties.getNotificationUrlEfetiva(), tokenCartao));
                // Depois do cartão, a navegação é interna (endereço relativo, como no simulado). O back_url enviado
                // ao Mercado Pago, obrigatório e público (https), nem chega a ser visitado num contrato autorizado.
                String acompanhamento = retornoInterno(i.referencia());
                transactionTemplate.executeWithoutResult(s -> assinaturaRepository.findById(i.assinaturaId()).ifPresent(a -> {
                    a.setContratoExterno(contrato.id());
                    a.setCheckoutUrl(acompanhamento);
                    assinaturaRepository.save(a);
                }));
                // A 1ª mensalidade é cobrada na hora: sincroniza já para o PRO aparecer sem esperar o webhook.
                try {
                    processamento.sincronizarAssinatura(i.assinaturaId(), OrigemHistorico.RECONCILIACAO);
                } catch (GatewayPagamento.IndisponivelException | GatewayPagamento.RecusouException e) {
                    LOG.info("Sincronizacao apos o cartao ficou para o webhook (assinatura {}): {}", i.assinaturaId(),
                            e.getMessage());
                }
                return new CheckoutDTO(acompanhamento, i.referencia());
            }
            // Pix na nossa tela (ARENA-123): o código fica na cobrança e o cliente vai para a página do Pix.
            String paginaPix = gerarPix(i.cobrancaId(), i.referenciaCobranca(), i.valor(), i.expiraEm(), emailPagador);
            transactionTemplate.executeWithoutResult(s -> assinaturaRepository.findById(i.assinaturaId()).ifPresent(a -> {
                a.setCheckoutUrl(paginaPix);
                assinaturaRepository.save(a);
            }));
            return new CheckoutDTO(paginaPix, i.referencia());
        } catch (GatewayPagamento.RecusouException e) {
            // Só o domínio do e-mail (nunca o endereço), para entender recusas por e-mail de conta.
            String dominio = emailPagador != null && emailPagador.contains("@")
                    ? emailPagador.substring(emailPagador.indexOf('@') + 1) : "-";
            LOG.info("Gateway recusou a criacao do checkout da assinatura {} (dominio do e-mail: {}): {}",
                    i.assinaturaId(), dominio, e.getMessage());
            transactionTemplate.executeWithoutResult(s -> assinaturaRepository.findById(i.assinaturaId()).ifPresent(a -> {
                usuarioRepository.travarPorId(a.getUsuarioId());
                processamento.expirarRecusado(a, OrigemHistorico.USUARIO);
                historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.CONTRATACAO_FALHOU, OrigemHistorico.USUARIO,
                        h -> {
                            h.setAssinaturaId(a.getId());
                            h.setMotivo("Gateway recusou");
                        });
            }));
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, i.modalidade() == ModalidadeAssinatura.CARTAO_RECORRENTE
                    ? MENSAGEM_CARTAO_RECUSADO
                    : "Não foi possível abrir o pagamento. Tente de novo em instantes.");
        } catch (GatewayPagamento.IndisponivelException e) {
            LOG.warn("Gateway indisponivel ao criar o checkout da assinatura {}: {}", i.assinaturaId(), e.getMessage());
            transactionTemplate.executeWithoutResult(s -> assinaturaRepository.findById(i.assinaturaId()).ifPresent(a -> {
                if (a.isCartao()) {
                    // Timeout: o contrato pode ter nascido. A conciliação procura pela referência antes de desistir.
                    operacaoService.enfileirar(TipoOperacaoPendente.CONCILIAR_CRIACAO, "CONCILIAR:assinatura:" + a.getId(),
                            OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId()).assinatura(a.getId()));
                } else {
                    usuarioRepository.travarPorId(a.getUsuarioId());
                    processamento.expirar(a, OrigemHistorico.USUARIO);
                }
            }));
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "O Mercado Pago não respondeu. Tente novamente em instantes.");
        }
    }

    /**
     * Cria o Pix no gateway (fora de transação) e guarda o código na cobrança (ARENA-123). Devolve a página do Pix,
     * relativa ao próprio site. A chave de idempotência inclui a validade: um Pix novo para a mesma cobrança (depois
     * de vencer o anterior) não devolve o pagamento antigo.
     */
    private String gerarPix(Long cobrancaId, String referenciaCobranca, java.math.BigDecimal valor, LocalDateTime expiraEm,
                            String emailPagador) {
        GatewayPagamento.PixGerado pix = gateway.criarPix(new GatewayPagamento.NovoPix(referenciaCobranca,
                "Arena Match PRO - 30 dias", emailPagador, valor, expiraEm, properties.getNotificationUrlEfetiva(),
                "PIX:" + referenciaCobranca + ":" + expiraEm.atZone(clock.getZone()).toEpochSecond()));
        String paginaPix = paginaPix(referenciaCobranca);
        transactionTemplate.executeWithoutResult(s -> cobrancaRepository.findById(cobrancaId).ifPresent(c -> {
            c.setCheckoutExterno(pix.pagamentoId());
            c.setCheckoutUrl(paginaPix);
            c.setCheckoutExpiraEm(expiraEm);
            c.setPixCopiaCola(pix.copiaECola());
            c.setPixQrBase64(pix.qrCodeBase64());
            cobrancaRepository.save(c);
        }));
        return paginaPix;
    }

    /** Página do Pix (ARENA-123), pela referência da cobrança. */
    private static String paginaPix(String referenciaCobranca) {
        return "pagamento-pix.xhtml?ref=" + referenciaCobranca;
    }

    /** Página que acompanha a confirmação do pagamento, relativa ao próprio site. */
    private static String retornoInterno(String referencia) {
        return "assinatura-retorno.xhtml?ref=" + referencia;
    }

    /**
     * Cartão já enviado ao Mercado Pago (ARENA-122): o contrato existe e nasceu autorizado, então não se cria outro
     * enquanto a contratação está no prazo. Vencido o prazo sem pagamento, segue a expiração comum.
     */
    private static boolean cartaoJaEnviado(Assinatura p, LocalDateTime agora) {
        return p.isCartao() && p.getContratoExterno() != null
                && p.getCheckoutExpiraEm() != null && p.getCheckoutExpiraEm().isAfter(agora);
    }

    /**
     * Cartão a caminho do Mercado Pago (outro clique ou aparelho, ou timeout à espera da conciliação): criar outro
     * contrato poderia cobrar duas vezes.
     */
    private static boolean cartaoEmEnvio(Assinatura p, LocalDateTime agora) {
        return p.isCartao() && p.getContratoExterno() == null && p.getCheckoutUrl() == null
                && p.getCheckoutExpiraEm() != null && p.getCheckoutExpiraEm().isAfter(agora);
    }

    /** CPF obrigatório para contratar (tomador da nota fiscal), validado mesmo com a validação do cadastro desligada. */
    private void garantirCpf(Usuario usuario, String cpfInformado) {
        if (cpfValidator.isValido(usuario.getCpf())) {
            return;
        }
        String cpf = cpfInformado == null ? "" : cpfInformado.replaceAll("\\D", "");
        if (!cpfValidator.isValido(cpf)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe um CPF válido para emitir a nota fiscal da assinatura.");
        }
        Optional<Usuario> dono = usuarioRepository.findByCpf(cpf);
        if (dono.isPresent() && !dono.get().getId().equals(usuario.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este CPF já está cadastrado em outra conta.");
        }
        usuario.setCpf(cpf);
        usuarioRepository.save(usuario);
    }

    /** GET /checkout/{referencia}/situacao: sincroniza sob demanda, no máximo a cada 5 s por assinatura. */
    public SituacaoCheckoutDTO situacao(String referencia) {
        Usuario usuario = usuarioAutenticado.exigirUsuario();
        Assinatura a = localizarDoUsuario(referencia, usuario.getId());
        if (a.getEstado() == EstadoAssinatura.PENDENTE && podeSincronizar(a)) {
            try {
                processamento.sincronizarAssinatura(a.getId(), OrigemHistorico.RECONCILIACAO);
            } catch (GatewayPagamento.IndisponivelException | GatewayPagamento.RecusouException e) {
                LOG.info("Sincronizacao sob demanda falhou para a assinatura {}: {}", a.getId(), e.getMessage());
            }
            a = assinaturaRepository.findById(a.getId()).orElseThrow();
        }
        Usuario atual = usuarioRepository.findById(usuario.getId()).orElseThrow();
        SituacaoCheckoutDTO dto = new SituacaoCheckoutDTO();
        dto.setAcessoAte(atual.getDataExpiracao());
        dto.setPlanoAssinatura(atual.getPlanoAssinatura());
        dto.setStatusPagamento(atual.getStatusPagamento());
        dto.setSituacao(switch (a.getEstado()) {
            case ATIVA, EM_ATRASO, CANCELAMENTO_AGENDADO -> SituacaoCheckoutDTO.CONFIRMADO;
            case EXPIRADA -> SituacaoCheckoutDTO.EXPIRADO;
            case PENDENTE -> recusado(a) ? SituacaoCheckoutDTO.RECUSADO : SituacaoCheckoutDTO.AGUARDANDO;
            default -> SituacaoCheckoutDTO.EXPIRADO;
        });
        return dto;
    }

    /**
     * GET /pix/{referencia} (ARENA-123): o Pix de uma cobrança do usuário do JWT e a situação do pagamento. Enquanto
     * a cobrança está aberta, sincroniza com o gateway (no máximo a cada 5 s). Serve à contratação e ao próximo período.
     */
    public PixDTO pix(String referenciaCobranca) {
        Usuario usuario = usuarioAutenticado.exigirUsuario();
        UUID ref;
        try {
            ref = UUID.fromString(referenciaCobranca);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado.");
        }
        Cobranca c = cobrancaRepository.findByReferencia(ref)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado."));
        Assinatura a = assinaturaRepository.findById(c.getAssinaturaId())
                .filter(x -> x.getUsuarioId().equals(usuario.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado."));
        if (c.getEstado() == EstadoCobranca.ABERTA && podeSincronizar(a)) {
            try {
                processamento.sincronizarAssinatura(a.getId(), OrigemHistorico.RECONCILIACAO);
            } catch (GatewayPagamento.IndisponivelException | GatewayPagamento.RecusouException e) {
                LOG.info("Sincronizacao do Pix falhou para a assinatura {}: {}", a.getId(), e.getMessage());
            }
            c = cobrancaRepository.findById(c.getId()).orElseThrow();
            a = assinaturaRepository.findById(a.getId()).orElseThrow();
        }
        Usuario atual = usuarioRepository.findById(usuario.getId()).orElseThrow();
        PixDTO dto = new PixDTO();
        dto.setReferencia(c.getReferencia().toString());
        dto.setValor(c.getValor());
        dto.setExpiraEm(c.getCheckoutExpiraEm());
        dto.setCopiaECola(c.getPixCopiaCola());
        dto.setQrCodeBase64(c.getPixQrBase64());
        dto.setSimulador(properties.isGatewaySimulado());
        dto.setAcessoAte(atual.getDataExpiracao());
        dto.setPlanoAssinatura(atual.getPlanoAssinatura());
        dto.setStatusPagamento(atual.getStatusPagamento());
        boolean vencido = c.getCheckoutExpiraEm() != null && !c.getCheckoutExpiraEm().isAfter(agora());
        if (c.getEstado() == EstadoCobranca.QUITADA) {
            dto.setSituacao(SituacaoCheckoutDTO.CONFIRMADO);
        } else if (c.getEstado() != EstadoCobranca.ABERTA || a.getEstado() == EstadoAssinatura.EXPIRADA
                || a.getEstado() == EstadoAssinatura.ENCERRADA || vencido || c.getPixCopiaCola() == null) {
            dto.setSituacao(SituacaoCheckoutDTO.EXPIRADO);
        } else {
            dto.setSituacao(SituacaoCheckoutDTO.AGUARDANDO);
        }
        return dto;
    }

    private boolean podeSincronizar(Assinatura a) {
        return a.getSincronizadaEm() == null || a.getSincronizadaEm().plusSeconds(SEGUNDOS_ENTRE_SINCRONIZACOES).isBefore(agora());
    }

    private boolean recusado(Assinatura a) {
        return cobrancaRepository.findByAssinaturaIdAndSequencia(a.getId(), 1)
                .map(c -> pagamentoRepository.findByCobrancaIdOrderByIdAsc(c.getId()))
                .filter(lista -> !lista.isEmpty())
                .map(lista -> lista.stream().allMatch(p -> p.getEstado() == EstadoPagamento.RECUSADO
                        || p.getEstado() == EstadoPagamento.CANCELADO))
                .orElse(false);
    }

    /** POST /minha/proximo-periodo (Pix): gera o link na hora, então nunca há link vencido no e-mail. */
    public CheckoutDTO pagarProximoPeriodo() {
        Usuario usuario = usuarioAutenticado.exigirUsuario();
        record Alvo(CheckoutDTO existente, Long assinaturaId, Long cobrancaId, String referencia, String referenciaCobranca,
                    LocalDateTime expiraEm, java.math.BigDecimal valor) {
        }
        Alvo alvo = transactionTemplate.execute(status -> {
            usuarioRepository.travarPorId(usuario.getId());
            Assinatura a = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuario.getId(), EstadoAssinatura.VIGENTES)
                    .filter(x -> x.getModalidade() == ModalidadeAssinatura.PIX_MENSAL)
                    .filter(x -> x.getEstado() != EstadoAssinatura.CANCELAMENTO_AGENDADO)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                            "Não há assinatura no Pix para pagar o próximo período."));
            LocalDateTime agora = agora();
            Cobranca c = cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA)
                    .stream().filter(x -> x.getSequencia() > 1).findFirst()
                    .orElseGet(() -> processamento.criarProximaCobranca(a));
            if (c.getCheckoutUrl() != null && c.getCheckoutExpiraEm() != null && c.getCheckoutExpiraEm().isAfter(agora)) {
                return new Alvo(new CheckoutDTO(c.getCheckoutUrl(), a.getReferencia().toString()), null, null, null, null, null, null);
            }
            return new Alvo(null, a.getId(), c.getId(), a.getReferencia().toString(), c.getReferencia().toString(),
                    agora.plusHours(parametroService.buscarHorasExpiracaoCheckout()), c.getValor());
        });
        if (alvo.existente() != null) {
            return alvo.existente();
        }
        try {
            String paginaPix = gerarPix(alvo.cobrancaId(), alvo.referenciaCobranca(), alvo.valor(), alvo.expiraEm(),
                    usuario.getEmail());
            return new CheckoutDTO(paginaPix, alvo.referencia());
        } catch (GatewayPagamento.RecusouException | GatewayPagamento.IndisponivelException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível gerar o pagamento agora. Tente novamente em instantes.");
        }
    }

    /** A referência pode ser a da assinatura ou a de uma cobrança; sempre do usuário do JWT. */
    Assinatura localizarDoUsuario(String referencia, Long usuarioId) {
        UUID ref;
        try {
            ref = UUID.fromString(referencia);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado.");
        }
        Optional<Assinatura> a = assinaturaRepository.findByReferencia(ref);
        if (a.isEmpty()) {
            a = cobrancaRepository.findByReferencia(ref).flatMap(c -> assinaturaRepository.findById(c.getAssinaturaId()));
        }
        return a.filter(x -> x.getUsuarioId().equals(usuarioId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado."));
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
