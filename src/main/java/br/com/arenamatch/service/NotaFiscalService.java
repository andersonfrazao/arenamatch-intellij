package br.com.arenamatch.service;

import br.com.arenamatch.integracao.nfse.EmissorNfse;
import br.com.arenamatch.config.NfseProperties;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.NotaFiscalEnvio;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.repository.NotaFiscalDocumentoRepository;
import br.com.arenamatch.repository.NotaFiscalEnvioRepository;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * NFS-e (ARENA-110, Parte A): uma nota por cobrança quitada, registrada na mesma transação do pagamento, e o
 * tratamento da devolução. Falha na nota nunca mexe no acesso do assinante.
 */
@Service
public class NotaFiscalService {

    static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NotaFiscalServicoRepository notaRepository;
    private final NotaFiscalDocumentoRepository documentoRepository;
    private final NotaFiscalEnvioRepository envioRepository;
    private final UsuarioRepository usuarioRepository;
    private final OperacaoPendenteService operacaoService;
    private final ParametroSistemaService parametroService;
    private final NfseProperties nfseProperties;
    private final ObjectProvider<EmissorNfse> emissorProvider;
    private final Clock clock;

    public NotaFiscalService(NotaFiscalServicoRepository notaRepository, NotaFiscalDocumentoRepository documentoRepository,
                             NotaFiscalEnvioRepository envioRepository, UsuarioRepository usuarioRepository,
                             OperacaoPendenteService operacaoService, ParametroSistemaService parametroService,
                             NfseProperties nfseProperties, ObjectProvider<EmissorNfse> emissorProvider, Clock clock) {
        this.notaRepository = notaRepository;
        this.documentoRepository = documentoRepository;
        this.envioRepository = envioRepository;
        this.usuarioRepository = usuarioRepository;
        this.operacaoService = operacaoService;
        this.parametroService = parametroService;
        this.nfseProperties = nfseProperties;
        this.emissorProvider = emissorProvider;
        this.clock = clock;
    }

    /** Pagamento aprovado: nota AGUARDANDO_EMISSAO, idempotente pelo UNIQUE de cobranca_id. */
    @Transactional
    public NotaFiscalServico registrarDevida(Cobranca cobranca, Pagamento pagamento, Usuario usuario, String plano) {
        Optional<NotaFiscalServico> existente = notaRepository.findByCobrancaId(cobranca.getId());
        if (existente.isPresent()) {
            return existente.get();
        }
        LocalDateTime aprovadoEm = pagamento.getAprovadoEm() != null ? pagamento.getAprovadoEm() : LocalDateTime.now(clock);
        NotaFiscalServico nota = new NotaFiscalServico();
        nota.setCobrancaId(cobranca.getId());
        nota.setPagamentoId(pagamento.getId());
        nota.setUsuarioId(usuario.getId());
        nota.setAmbiente(nfseProperties.getAmbiente());
        nota.setStatus(StatusNotaFiscal.AGUARDANDO_EMISSAO);
        String cpf = usuario.getCpf() == null ? "" : usuario.getCpf().replaceAll("\\D", "");
        nota.setTomadorCpf(cpf.length() > 11 ? cpf.substring(0, 11) : cpf);
        nota.setTomadorNome(usuario.getNome() == null ? "" : abreviar(usuario.getNome(), 150));
        nota.setValorServico(pagamento.getValor());
        nota.setCompetencia(aprovadoEm.toLocalDate());
        nota.setPeriodoInicio(cobranca.getInicioPeriodo() != null ? cobranca.getInicioPeriodo() : aprovadoEm);
        nota.setPeriodoFim(cobranca.getFimPeriodo() != null ? cobranca.getFimPeriodo() : aprovadoEm.plusMonths(1));
        nota.setDescricao(descricao(plano, nota.getPeriodoInicio(), nota.getPeriodoFim()));
        nota.setCodigoTributacaoNacional(nfseProperties.getCodigoTributacaoNacional());
        nota.setCodigoTributacaoMunicipal(nfseProperties.getCodigoTributacaoMunicipal());
        nota.setCodigoNbs(nfseProperties.getCodigoNbs());
        NotaFiscalServico salva = notaRepository.save(nota);
        if (emissaoAutomaticaAtiva()) {
            operacaoService.enfileirar(TipoOperacaoPendente.EMITIR_NFSE, "NFSE:EMITIR:nota:" + salva.getId(),
                    OperacaoPendenteService.Refs.de().usuario(usuario.getId()).notaFiscal(salva.getId()));
        }
        return salva;
    }

    /** Devolução confirmada pelo gateway (seção 5.3). Uma contestação aberta, sozinha, não chega aqui. */
    @Transactional
    public void registrarDevolucao(Long cobrancaId) {
        notaRepository.findByCobrancaId(cobrancaId).ifPresent(this::aplicarDevolucao);
    }

    /** Aplica a devolução a uma nota (também chamado quando uma emissão em andamento termina EMITIDA). */
    @Transactional
    public void aplicarDevolucao(NotaFiscalServico nota) {
        switch (nota.getStatus()) {
            case AGUARDANDO_EMISSAO, ERRO_EMISSAO -> nota.setStatus(StatusNotaFiscal.DISPENSADA);
            case EMITIDA -> {
                nota.setStatus(StatusNotaFiscal.AGUARDANDO_CANCELAMENTO);
                nota.setMotivoCancelamento(nfseProperties.getMotivoCancelamento() + " - "
                        + nfseProperties.getJustificativaCancelamento());
                if (emissaoAutomaticaAtiva()) {
                    operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_NFSE, "NFSE:CANCELAR:nota:" + nota.getId(),
                            OperacaoPendenteService.Refs.de().usuario(nota.getUsuarioId()).notaFiscal(nota.getId()));
                }
            }
            default -> {
                // PROCESSANDO: a emissão confere a devolução ao terminar. Já cancelada ou dispensada: nada a fazer.
            }
        }
        notaRepository.save(nota);
    }

    /** A automação só vale com o parâmetro ligado e um emissor disponível (hoje, só o simulado). */
    public boolean emissaoAutomaticaAtiva() {
        return parametroService.buscarNfseEmissaoAutomatica() && emissorConfigurado();
    }

    public boolean emissorConfigurado() {
        return emissorProvider.getIfAvailable() != null;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<NotaFiscalResumoDTO> listarDoUsuario(Long usuarioId) {
        return paraResumo(notaRepository.findByUsuarioIdOrderByCriadoEmDesc(usuarioId));
    }

    /** Download pelo dono (Minha assinatura): a nota precisa ser do usuário do JWT. */
    @Transactional(readOnly = true)
    public NotaFiscalDocumento documentoDoUsuario(Long notaId, TipoDocumentoNotaFiscal tipo, Long usuarioId) {
        NotaFiscalServico nota = notaRepository.findById(notaId)
                .filter(n -> n.getUsuarioId().equals(usuarioId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nota fiscal não encontrada."));
        return documento(nota.getId(), tipo);
    }

    @Transactional(readOnly = true)
    public NotaFiscalDocumento documento(Long notaId, TipoDocumentoNotaFiscal tipo) {
        NotaFiscalDocumento d = documentoRepository.findByNotaFiscalIdAndTipo(notaId, tipo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Arquivo da nota não encontrado."));
        d.getConteudo();
        return d;
    }

    public List<NotaFiscalResumoDTO> paraResumo(List<NotaFiscalServico> notas) {
        if (notas.isEmpty()) {
            return List.of();
        }
        Collection<Long> ids = notas.stream().map(NotaFiscalServico::getId).toList();
        Map<Long, Set<TipoDocumentoNotaFiscal>> tipos = new HashMap<>();
        for (Object[] linha : documentoRepository.buscarTipos(ids)) {
            tipos.computeIfAbsent((Long) linha[0], k -> new HashSet<>()).add((TipoDocumentoNotaFiscal) linha[1]);
        }
        Map<Long, Usuario> usuarios = new HashMap<>();
        usuarioRepository.findAllById(notas.stream().map(NotaFiscalServico::getUsuarioId).distinct().toList())
                .forEach(u -> usuarios.put(u.getId(), u));
        LocalDateTime agora = LocalDateTime.now(clock);
        return notas.stream().map(n -> {
            NotaFiscalResumoDTO dto = new NotaFiscalResumoDTO();
            dto.setId(n.getId());
            dto.setUsuarioId(n.getUsuarioId());
            Usuario u = usuarios.get(n.getUsuarioId());
            dto.setClienteNome(n.getTomadorNome());
            dto.setClienteEmail(u != null ? u.getEmail() : null);
            dto.setCpfMascarado(mascararCpf(n.getTomadorCpf()));
            dto.setPlano(planoDaDescricao(n.getDescricao()));
            dto.setValor(n.getValorServico());
            dto.setPagamentoEm(n.getCompetencia() != null ? n.getCompetencia().atStartOfDay() : null);
            dto.setCompetencia(n.getCompetencia());
            dto.setPeriodoInicio(n.getPeriodoInicio());
            dto.setPeriodoFim(n.getPeriodoFim());
            dto.setStatus(n.getStatus());
            dto.setNumeroNfse(n.getNumeroNfse());
            dto.setChaveAcesso(n.getChaveAcesso());
            dto.setOrigemEmissao(n.getOrigemEmissao());
            dto.setOrigemCancelamento(n.getOrigemCancelamento());
            dto.setEmitidaEm(n.getEmitidaEm());
            dto.setCanceladaEm(n.getCanceladaEm());
            dto.setDiasDesdeEmissao(n.getEmitidaEm() != null ? ChronoUnit.DAYS.between(n.getEmitidaEm().toLocalDate(),
                    agora.toLocalDate()) : null);
            dto.setUltimoErro(n.getUltimoErro());
            Optional<NotaFiscalEnvio> envio = envioRepository.findFirstByNotaFiscalIdOrderByEnviadoEmDescIdDesc(n.getId());
            envio.ifPresent(e -> {
                dto.setUltimoEnvioEm(e.getEnviadoEm());
                dto.setUltimoEnvioSucesso(e.isSucesso());
            });
            Set<TipoDocumentoNotaFiscal> t = tipos.getOrDefault(n.getId(), Set.of());
            dto.setTemPdf(t.contains(TipoDocumentoNotaFiscal.PDF_DANFSE));
            dto.setTemXml(t.contains(TipoDocumentoNotaFiscal.XML_NFSE));
            dto.setTemXmlCancelamento(t.contains(TipoDocumentoNotaFiscal.XML_EVENTO_CANCELAMENTO));
            return dto;
        }).toList();
    }

    public static final Set<StatusNotaFiscal> PENDENTES_DE_ACAO = EnumSet.of(StatusNotaFiscal.AGUARDANDO_EMISSAO,
            StatusNotaFiscal.ERRO_EMISSAO, StatusNotaFiscal.AGUARDANDO_CANCELAMENTO, StatusNotaFiscal.ERRO_CANCELAMENTO,
            StatusNotaFiscal.PROCESSANDO, StatusNotaFiscal.CANCELANDO);

    /** Descrição da nota: o fim do período é o último dia coberto. */
    public static String descricao(String plano, LocalDateTime inicio, LocalDateTime fimExclusivo) {
        String fim = fimExclusivo.minusSeconds(1).toLocalDate().format(DATA_BR);
        return "Assinatura mensal Arena Match - Plano " + (plano == null ? "PRO" : plano) + " - período "
                + inicio.toLocalDate().format(DATA_BR) + " a " + fim;
    }

    /** ***.456.789-** */
    public static String mascararCpf(String cpf) {
        if (cpf == null || cpf.length() != 11) {
            return "***";
        }
        return "***." + cpf.substring(3, 6) + "." + cpf.substring(6, 9) + "-**";
    }

    private static String planoDaDescricao(String descricao) {
        if (descricao == null) {
            return null;
        }
        int i = descricao.indexOf("Plano ");
        if (i < 0) {
            return null;
        }
        int fim = descricao.indexOf(" ", i + 6);
        return fim > 0 ? descricao.substring(i + 6, fim) : descricao.substring(i + 6);
    }

    private static String abreviar(String texto, int max) {
        return texto.length() > max ? texto.substring(0, max) : texto;
    }
}
