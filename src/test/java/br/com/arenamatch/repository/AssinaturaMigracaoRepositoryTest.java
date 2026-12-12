package br.com.arenamatch.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.EventoGateway;
import br.com.arenamatch.entity.HistoricoAssinatura;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.NotaFiscalEnvio;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * ARENA-112/110: migrations da cobrança em PostgreSQL real e descartável. Confere a carga inicial e os índices únicos
 * que impedem cobrança dupla (duas assinaturas vigentes, mesmo ciclo, mesmo evento do gateway, duas notas por cobrança).
 * Rode com ARENA112_TEST_DB_URL/USER/PASSWORD apontando para um container temporário.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${ARENA112_TEST_DB_URL}",
        "spring.datasource.username=${ARENA112_TEST_DB_USER:postgres}",
        "spring.datasource.password=${ARENA112_TEST_DB_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=none", "spring.flyway.enabled=true", "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "ARENA112_TEST_DB_URL", matches = ".+")
class AssinaturaMigracaoRepositoryTest {

    @Autowired private EntityManager em;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanoOfertaRepository ofertas;

    private Long usuarioId;
    private Long ofertaId;

    @BeforeEach
    void preparar() {
        Usuario u = new Usuario();
        u.setNome("Cobrança de teste");
        u.setEmail(UUID.randomUUID() + "@teste.local");
        u.setSenha("teste");
        u.setCpf(UUID.randomUUID().toString().replace("-", "").substring(0, 11));
        u.setPerfil(Perfil.REPRESENTANTE);
        u.setPlanoAssinatura(PlanoAssinatura.BASICO);
        u.setStatusPagamento(StatusPagamento.EXPIRADO);
        em.persist(u);
        em.flush();
        usuarioId = u.getId();
        ofertaId = jdbc.queryForObject("SELECT id FROM plano_oferta WHERE plano = 'PRO' AND periodicidade = 'MENSAL'", Long.class);
    }

    @Test
    void cargaInicialSoComOProMensalAVendaETesteDe120Dias() {
        var aVenda = ofertas.findByDisponivelVendaTrueOrderByPlanoAscPeriodicidadeAsc();
        assertEquals(1, aVenda.size());
        assertEquals(0, new java.math.BigDecimal("19.90").compareTo(aVenda.get(0).getValor()));
        assertEquals("120", jdbc.queryForObject("SELECT valor FROM parametro_sistema WHERE chave = 'DIAS_TRIAL'", String.class));
        assertEquals("false",
                jdbc.queryForObject("SELECT valor FROM parametro_sistema WHERE chave = 'NFSE_EMISSAO_AUTOMATICA'", String.class));
    }

    /** Sem ddl-auto=validate (há divergências antigas fora da cobrança): consulta cada entidade nova por JPQL. */
    @Test
    void entidadesDaCobrancaBatemComAsTabelas() {
        Long a = assinatura("ATIVA");
        Long c = cobranca(a, 1);
        nota(c, pagamento(c));
        jdbc.update("INSERT INTO historico_assinatura (usuario_id, assinatura_id, acao, origem) VALUES (?, ?, 'CONTRATACAO_INICIADA', 'USUARIO')",
                usuarioId, a);
        for (Class<?> entidade : List.of(PlanoOferta.class, Assinatura.class, Cobranca.class, Pagamento.class,
                PedidoCancelamento.class, AjustePagamento.class, ConcessaoAcesso.class, EventoGateway.class,
                OperacaoPendente.class, HistoricoAssinatura.class, NotaFiscalServico.class, NotaFiscalDocumento.class,
                NotaFiscalEnvio.class)) {
            em.createQuery("select x from " + entidade.getSimpleName() + " x", entidade).getResultList();
        }
        em.clear();
        assertEquals(1, em.createQuery("select n from NotaFiscalServico n where n.cobrancaId is not null", NotaFiscalServico.class)
                .getResultList().size());
    }

    @Test
    void umaAssinaturaVigentePorUsuario() {
        assinatura("ATIVA");
        assinatura("ENCERRADA");
        assinatura("PENDENTE");

        assertThrows(DataIntegrityViolationException.class, () -> assinatura("CANCELAMENTO_AGENDADO"));
    }

    @Test
    void umaContratacaoPendentePorUsuario() {
        assinatura("PENDENTE");

        assertThrows(DataIntegrityViolationException.class, () -> assinatura("PENDENTE"));
    }

    // No PostgreSQL a transação aborta depois de um erro: cada teste termina na única violação esperada.
    @Test
    void mesmoCicloNaoGeraDuasCobrancas() {
        Long a = assinatura("ATIVA");
        cobranca(a, 1);
        cobranca(a, 2);

        assertThrows(DataIntegrityViolationException.class, () -> cobranca(a, 1));
    }

    @Test
    void umaNotaFiscalPorCobranca() {
        Long c1 = cobranca(assinatura("ATIVA"), 1);
        Long pagamentoId = pagamento(c1);
        nota(c1, pagamentoId);

        assertThrows(DataIntegrityViolationException.class, () -> nota(c1, pagamentoId));
    }

    @Test
    void mesmoEventoDoGatewayEntraUmaVez() {
        String sql = "INSERT INTO evento_gateway (gateway, ambiente, chave_evento, topico, recurso_externo, estado) "
                + "VALUES ('MERCADO_PAGO', 'TESTE', ?, 'payment', '1', 'PENDENTE')";
        jdbc.update(sql, "N:123");

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(sql, "N:123"));
    }

    @Test
    void periodoDeAcessoComOrigemUnica() {
        String sql = "INSERT INTO concessao_acesso (usuario_id, plano, origem, inicio_em, fim_em, chave_origem) "
                + "VALUES (?, 'PREMIUM', 'TRIAL', now(), now() + interval '120 days', ?)";
        jdbc.update(sql, usuarioId, "TRIAL:usuario:" + usuarioId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(sql, usuarioId, "TRIAL:usuario:" + usuarioId));
    }

    private Long assinatura(String estado) {
        return jdbc.queryForObject("INSERT INTO assinatura (usuario_id, oferta_id, modalidade, origem, estado, referencia, gateway, ambiente) "
                + "VALUES (?, ?, 'CARTAO_RECORRENTE', 'NOVA', ?, ?, 'SIMULADO', 'TESTE') RETURNING id",
                Long.class, usuarioId, ofertaId, estado, UUID.randomUUID());
    }

    private Long cobranca(Long assinaturaId, int sequencia) {
        return jdbc.queryForObject("INSERT INTO cobranca (assinatura_id, oferta_id, referencia, sequencia, valor, estado) "
                + "VALUES (?, ?, ?, ?, 19.90, 'ABERTA') RETURNING id", Long.class, assinaturaId, ofertaId, UUID.randomUUID(), sequencia);
    }

    private Long pagamento(Long cobrancaId) {
        return jdbc.queryForObject("INSERT INTO pagamento (cobranca_id, pagamento_externo, meio, valor, estado) "
                + "VALUES (?, ?, 'PIX', 19.90, 'APROVADO') RETURNING id", Long.class, cobrancaId, UUID.randomUUID().toString());
    }

    private void nota(Long cobrancaId, Long pagamentoId) {
        jdbc.update("INSERT INTO nota_fiscal_servico (cobranca_id, pagamento_id, usuario_id, ambiente, status, tomador_cpf, tomador_nome, "
                + "valor_servico, competencia, periodo_inicio, periodo_fim, descricao, codigo_tributacao_nacional, "
                + "codigo_tributacao_municipal, codigo_nbs) VALUES (?, ?, ?, 'HOMOLOGACAO', 'AGUARDANDO_EMISSAO', "
                + "'52998224725', 'Fulano', 19.90, CURRENT_DATE, now(), now() + interval '30 days', 'Assinatura PRO', "
                + "'110301', '001', '123012100')", cobrancaId, pagamentoId, usuarioId);
    }
}
