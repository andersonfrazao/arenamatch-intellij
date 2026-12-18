-- Tabelas da nota fiscal de serviço (ARENA-110). Ficam na sequência da ARENA-112 porque dependem
-- de cobranca e pagamento, e o Flyway aplica as migrations pela ordem numérica (uma V110 rodaria antes).

CREATE SEQUENCE seq_nota_fiscal_servico START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_nota_fiscal_documento START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_nota_fiscal_envio START WITH 1 INCREMENT BY 1;
-- Numeração própria das DPS emitidas pela API: atribuída uma vez e nunca reaproveitada.
CREATE SEQUENCE seq_nfse_numero_dps START WITH 1 INCREMENT BY 1;

CREATE TABLE nota_fiscal_servico (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_nota_fiscal_servico'),
    cobranca_id BIGINT NOT NULL UNIQUE REFERENCES cobranca(id),
    pagamento_id BIGINT NOT NULL REFERENCES pagamento(id),
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    ambiente VARCHAR(12) NOT NULL,
    serie_dps VARCHAR(10),
    numero_dps VARCHAR(20),
    id_dps VARCHAR(60),
    chave_acesso VARCHAR(60),
    numero_nfse VARCHAR(20),
    status VARCHAR(30) NOT NULL,
    origem_emissao VARCHAR(10),
    origem_cancelamento VARCHAR(10),
    tentativas INT NOT NULL DEFAULT 0,
    ultimo_erro VARCHAR(500),
    tomador_cpf VARCHAR(11) NOT NULL,
    tomador_nome VARCHAR(150) NOT NULL,
    valor_servico NUMERIC(12,2) NOT NULL,
    competencia DATE NOT NULL,
    periodo_inicio TIMESTAMP NOT NULL,
    periodo_fim TIMESTAMP NOT NULL,
    descricao VARCHAR(500) NOT NULL,
    codigo_tributacao_nacional VARCHAR(10) NOT NULL,
    codigo_tributacao_municipal VARCHAR(10) NOT NULL,
    codigo_nbs VARCHAR(12) NOT NULL,
    emitida_em TIMESTAMP,
    cancelada_em TIMESTAMP,
    motivo_cancelamento VARCHAR(500),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    versao BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_nfse_ambiente CHECK (ambiente IN ('HOMOLOGACAO', 'PRODUCAO')),
    CONSTRAINT ck_nfse_status CHECK (status IN ('AGUARDANDO_EMISSAO', 'PROCESSANDO', 'EMITIDA', 'ERRO_EMISSAO', 'DISPENSADA',
                                                'AGUARDANDO_CANCELAMENTO', 'CANCELANDO', 'CANCELADA', 'ERRO_CANCELAMENTO')),
    CONSTRAINT ck_nfse_origem_emissao CHECK (origem_emissao IS NULL OR origem_emissao IN ('PORTAL', 'API')),
    CONSTRAINT ck_nfse_origem_cancelamento CHECK (origem_cancelamento IS NULL OR origem_cancelamento IN ('PORTAL', 'API'))
);

CREATE UNIQUE INDEX uq_nfse_id_dps ON nota_fiscal_servico (id_dps) WHERE id_dps IS NOT NULL;
CREATE UNIQUE INDEX uq_nfse_chave_acesso ON nota_fiscal_servico (chave_acesso) WHERE chave_acesso IS NOT NULL;
CREATE INDEX ix_nfse_status ON nota_fiscal_servico (status);
CREATE INDEX ix_nfse_usuario ON nota_fiscal_servico (usuario_id);
CREATE INDEX ix_nfse_emitida_em ON nota_fiscal_servico (emitida_em);

-- Arquivos da nota (XML e PDF) no banco: entram no backup e ficam com a nota pelos 5 anos.
CREATE TABLE nota_fiscal_documento (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_nota_fiscal_documento'),
    nota_fiscal_id BIGINT NOT NULL REFERENCES nota_fiscal_servico(id),
    tipo VARCHAR(30) NOT NULL,
    nome_arquivo VARCHAR(150) NOT NULL,
    content_type VARCHAR(60) NOT NULL,
    tamanho_bytes INT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    conteudo BYTEA NOT NULL,
    origem VARCHAR(12) NOT NULL,
    admin_id BIGINT REFERENCES usuario(id),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_nfse_documento_tipo UNIQUE (nota_fiscal_id, tipo),
    CONSTRAINT ck_nfse_documento_tipo CHECK (tipo IN ('XML_NFSE', 'PDF_DANFSE', 'XML_EVENTO_CANCELAMENTO')),
    CONSTRAINT ck_nfse_documento_origem CHECK (origem IN ('IMPORTACAO', 'API'))
);

-- Cada e-mail da nota ao cliente.
CREATE TABLE nota_fiscal_envio (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_nota_fiscal_envio'),
    nota_fiscal_id BIGINT NOT NULL REFERENCES nota_fiscal_servico(id),
    email_destino VARCHAR(150) NOT NULL,
    enviado_em TIMESTAMP NOT NULL,
    origem VARCHAR(15) NOT NULL,
    admin_id BIGINT REFERENCES usuario(id),
    sucesso BOOLEAN NOT NULL,
    erro VARCHAR(300),
    CONSTRAINT ck_nfse_envio_origem CHECK (origem IN ('AUTOMATICO', 'REENVIO_ADMIN'))
);

CREATE INDEX ix_nfse_envio_nota ON nota_fiscal_envio (nota_fiscal_id, enviado_em);

ALTER TABLE operacao_pendente
    ADD CONSTRAINT fk_operacao_pendente_nota_fiscal FOREIGN KEY (nota_fiscal_id) REFERENCES nota_fiscal_servico(id);
ALTER TABLE historico_assinatura
    ADD CONSTRAINT fk_historico_nota_fiscal FOREIGN KEY (nota_fiscal_id) REFERENCES nota_fiscal_servico(id);
