-- ARENA-112 (épico ARENA-60): base da cobrança do PRO.
-- O acesso passa a vir de períodos (concessao_acesso); as colunas de plano em usuario viram projeção.
-- Todas as tabelas da cobrança nascem aqui, mesmo as usadas só a partir da ARENA-113.

CREATE SEQUENCE seq_plano_oferta START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_assinatura START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_cobranca START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_pagamento START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_ajuste_pagamento START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_pedido_cancelamento START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_protocolo_cancelamento START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_concessao_acesso START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_evento_gateway START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_operacao_pendente START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_historico_assinatura START WITH 1 INCREMENT BY 1;

-- Preço versionado: mudar o preço cria uma versão nova; contratos antigos apontam para a contratada.
CREATE TABLE plano_oferta (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_plano_oferta'),
    plano VARCHAR(20) NOT NULL,
    periodicidade VARCHAR(10) NOT NULL,
    meses SMALLINT NOT NULL,
    versao INT NOT NULL,
    valor NUMERIC(12,2) NOT NULL,
    moeda CHAR(3) NOT NULL DEFAULT 'BRL',
    disponivel_venda BOOLEAN NOT NULL DEFAULT FALSE,
    vigente_desde TIMESTAMP,
    vigente_ate TIMESTAMP,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_plano_oferta_plano CHECK (plano IN ('PRO', 'PREMIUM')),
    CONSTRAINT ck_plano_oferta_periodicidade CHECK (periodicidade IN ('MENSAL', 'ANUAL')),
    CONSTRAINT ck_plano_oferta_meses CHECK (meses IN (1, 12)),
    CONSTRAINT ck_plano_oferta_valor CHECK (valor > 0),
    CONSTRAINT ck_plano_oferta_moeda CHECK (moeda = 'BRL'),
    CONSTRAINT uq_plano_oferta_versao UNIQUE (plano, periodicidade, versao)
);

-- O contrato do usuário com o gateway.
CREATE TABLE assinatura (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_assinatura'),
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    oferta_id BIGINT NOT NULL REFERENCES plano_oferta(id),
    modalidade VARCHAR(20) NOT NULL,
    origem VARCHAR(20) NOT NULL,
    estado VARCHAR(25) NOT NULL,
    referencia UUID NOT NULL UNIQUE,
    gateway VARCHAR(20) NOT NULL,
    conta_recebedora VARCHAR(30),
    ambiente VARCHAR(10) NOT NULL,
    contrato_externo VARCHAR(60),
    checkout_url TEXT,
    checkout_expira_em TIMESTAMP,
    aceite_termos_em TIMESTAMP,
    versao_termos VARCHAR(20),
    inicio_em TIMESTAMP,
    pago_ate TIMESTAMP,
    proxima_cobranca_em TIMESTAMP,
    cancelamento_solicitado_em TIMESTAMP,
    encerrada_em TIMESTAMP,
    motivo_encerramento VARCHAR(30),
    sincronizada_em TIMESTAMP,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    versao BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_assinatura_modalidade CHECK (modalidade IN ('CARTAO_RECORRENTE', 'PIX_MENSAL', 'ANUAL')),
    CONSTRAINT ck_assinatura_origem CHECK (origem IN ('NOVA', 'REATIVACAO', 'TROCA_PERIODICIDADE')),
    CONSTRAINT ck_assinatura_estado CHECK (estado IN ('PENDENTE', 'ATIVA', 'EM_ATRASO', 'CANCELAMENTO_AGENDADO',
                                                      'ENCERRADA', 'EXPIRADA', 'DESFEITA')),
    CONSTRAINT ck_assinatura_ambiente CHECK (ambiente IN ('TESTE', 'PRODUCAO'))
);

-- O que é devido por um período. A referência é o external_reference dos checkouts avulsos (Pix).
CREATE TABLE cobranca (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_cobranca'),
    assinatura_id BIGINT NOT NULL REFERENCES assinatura(id),
    oferta_id BIGINT NOT NULL REFERENCES plano_oferta(id),
    referencia UUID NOT NULL UNIQUE,
    tipo VARCHAR(10) NOT NULL DEFAULT 'CICLO',
    sequencia INT NOT NULL,
    inicio_periodo TIMESTAMP,
    fim_periodo TIMESTAMP,
    vence_em TIMESTAMP,
    valor NUMERIC(12,2) NOT NULL,
    moeda CHAR(3) NOT NULL DEFAULT 'BRL',
    estado VARCHAR(15) NOT NULL,
    checkout_externo VARCHAR(60),
    checkout_url TEXT,
    checkout_expira_em TIMESTAMP,
    fatura_externa VARCHAR(60),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_cobranca_tipo CHECK (tipo IN ('CICLO', 'AJUSTE')),
    CONSTRAINT ck_cobranca_estado CHECK (estado IN ('ABERTA', 'QUITADA', 'VENCIDA', 'CANCELADA', 'REVERTIDA')),
    CONSTRAINT ck_cobranca_periodo CHECK (fim_periodo IS NULL OR inicio_periodo IS NULL OR fim_periodo > inicio_periodo),
    CONSTRAINT ck_cobranca_valor CHECK (valor > 0)
);

-- Cada transação do gateway. Divergência preenchida = não concede acesso.
CREATE TABLE pagamento (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_pagamento'),
    cobranca_id BIGINT NOT NULL REFERENCES cobranca(id),
    pagamento_externo VARCHAR(60) NOT NULL UNIQUE,
    meio VARCHAR(20) NOT NULL,
    parcelas SMALLINT,
    valor NUMERIC(12,2) NOT NULL,
    valor_pago_comprador NUMERIC(12,2),
    moeda CHAR(3),
    estado VARCHAR(15) NOT NULL,
    estado_gateway VARCHAR(30),
    detalhe_gateway VARCHAR(60),
    divergencia VARCHAR(30),
    aprovado_em TIMESTAMP,
    atualizado_gateway_em TIMESTAMP,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_pagamento_meio CHECK (meio IN ('PIX', 'CARTAO_CREDITO', 'CARTAO_DEBITO', 'SALDO_MP', 'OUTRO')),
    CONSTRAINT ck_pagamento_estado CHECK (estado IN ('PENDENTE', 'APROVADO', 'RECUSADO', 'CANCELADO')),
    CONSTRAINT ck_pagamento_divergencia CHECK (divergencia IS NULL OR divergencia IN ('CONTA', 'AMBIENTE', 'VALOR', 'MOEDA', 'REFERENCIA'))
);

-- Protocolo de cancelamento e de arrependimento.
CREATE TABLE pedido_cancelamento (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_pedido_cancelamento'),
    assinatura_id BIGINT NOT NULL REFERENCES assinatura(id),
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    protocolo VARCHAR(20) NOT NULL UNIQUE,
    tipo VARCHAR(20) NOT NULL,
    canal VARCHAR(10) NOT NULL,
    cobranca_id BIGINT REFERENCES cobranca(id),
    acesso_ate TIMESTAMP,
    valor_devolver NUMERIC(12,2),
    estado VARCHAR(15) NOT NULL,
    recebido_em TIMESTAMP NOT NULL,
    concluido_em TIMESTAMP,
    motivo_usuario VARCHAR(500),
    CONSTRAINT ck_pedido_tipo CHECK (tipo IN ('FIM_RENOVACAO', 'ARREPENDIMENTO')),
    CONSTRAINT ck_pedido_canal CHECK (canal IN ('APP', 'GATEWAY')),
    CONSTRAINT ck_pedido_estado CHECK (estado IN ('RECEBIDO', 'PROCESSANDO', 'CONCLUIDO', 'REVERTIDO'))
);

-- Devoluções, estornos e contestações.
CREATE TABLE ajuste_pagamento (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_ajuste_pagamento'),
    pagamento_id BIGINT NOT NULL REFERENCES pagamento(id),
    pedido_id BIGINT REFERENCES pedido_cancelamento(id),
    chave_operacao UUID NOT NULL UNIQUE,
    tipo VARCHAR(30) NOT NULL,
    ajuste_externo VARCHAR(60),
    estado VARCHAR(15) NOT NULL,
    valor NUMERIC(12,2) NOT NULL,
    motivo VARCHAR(200),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    liquidado_em TIMESTAMP,
    CONSTRAINT ck_ajuste_tipo CHECK (tipo IN ('DEVOLUCAO_ARREPENDIMENTO', 'DEVOLUCAO_DUPLICIDADE', 'DEVOLUCAO_POS_CANCELAMENTO',
                                              'ESTORNO_EXTERNO', 'CONTESTACAO')),
    CONSTRAINT ck_ajuste_estado CHECK (estado IN ('SOLICITADO', 'PROCESSANDO', 'CONFIRMADO', 'RECUSADO', 'REVERTIDO')),
    CONSTRAINT ck_ajuste_valor CHECK (valor > 0)
);

-- O direito de acesso: períodos [inicio_em, fim_em). O teste concede PREMIUM (que inclui o PRO).
CREATE TABLE concessao_acesso (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_concessao_acesso'),
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    plano VARCHAR(20) NOT NULL,
    origem VARCHAR(15) NOT NULL,
    cobranca_id BIGINT REFERENCES cobranca(id),
    chave_origem VARCHAR(80) NOT NULL UNIQUE,
    inicio_em TIMESTAMP NOT NULL,
    fim_em TIMESTAMP NOT NULL,
    revogada_em TIMESTAMP,
    motivo_revogacao VARCHAR(200),
    operador_id BIGINT REFERENCES usuario(id),
    motivo VARCHAR(500),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_concessao_plano CHECK (plano IN ('PRO', 'PREMIUM')),
    CONSTRAINT ck_concessao_origem CHECK (origem IN ('PAGAMENTO', 'TOLERANCIA', 'TRIAL')),
    CONSTRAINT ck_concessao_cobranca CHECK (origem = 'TRIAL' OR cobranca_id IS NOT NULL),
    CONSTRAINT ck_concessao_periodo CHECK (fim_em > inicio_em)
);

-- Caixa de entrada dos webhooks: só ids, nenhum dado pessoal.
CREATE TABLE evento_gateway (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_evento_gateway'),
    gateway VARCHAR(20) NOT NULL,
    ambiente VARCHAR(10) NOT NULL,
    chave_evento VARCHAR(80) NOT NULL,
    topico VARCHAR(60),
    acao VARCHAR(60),
    recurso_externo VARCHAR(60),
    payload JSONB,
    estado VARCHAR(15) NOT NULL,
    tentativas INT NOT NULL DEFAULT 0,
    proxima_execucao_em TIMESTAMP,
    bloqueado_ate TIMESTAMP,
    recebido_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processado_em TIMESTAMP,
    ultimo_erro VARCHAR(500),
    CONSTRAINT uq_evento_gateway UNIQUE (gateway, chave_evento),
    CONSTRAINT ck_evento_estado CHECK (estado IN ('PENDENTE', 'EM_EXECUCAO', 'PROCESSADO', 'IGNORADO', 'ERRO'))
);

-- Outbox de comandos: a intenção é gravada na transação do ato; a chamada externa acontece depois.
CREATE TABLE operacao_pendente (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_operacao_pendente'),
    tipo VARCHAR(30) NOT NULL,
    usuario_id BIGINT REFERENCES usuario(id),
    assinatura_id BIGINT REFERENCES assinatura(id),
    cobranca_id BIGINT REFERENCES cobranca(id),
    pedido_id BIGINT REFERENCES pedido_cancelamento(id),
    ajuste_id BIGINT REFERENCES ajuste_pagamento(id),
    nota_fiscal_id BIGINT,
    chave_negocio VARCHAR(120) NOT NULL UNIQUE,
    parametros JSONB,
    estado VARCHAR(15) NOT NULL,
    tentativas INT NOT NULL DEFAULT 0,
    proxima_execucao_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    bloqueado_ate TIMESTAMP,
    criada_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    concluida_em TIMESTAMP,
    ultimo_erro VARCHAR(500),
    CONSTRAINT ck_operacao_estado CHECK (estado IN ('PENDENTE', 'EM_EXECUCAO', 'CONCLUIDA', 'ERRO_DEFINITIVO'))
);

-- Trilha só de inserção.
CREATE TABLE historico_assinatura (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_historico_assinatura'),
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    assinatura_id BIGINT REFERENCES assinatura(id),
    cobranca_id BIGINT REFERENCES cobranca(id),
    pagamento_id BIGINT REFERENCES pagamento(id),
    pedido_id BIGINT REFERENCES pedido_cancelamento(id),
    evento_id BIGINT REFERENCES evento_gateway(id),
    operador_id BIGINT REFERENCES usuario(id),
    nota_fiscal_id BIGINT,
    acao VARCHAR(40) NOT NULL,
    estado_anterior VARCHAR(25),
    estado_novo VARCHAR(25),
    plano_anterior VARCHAR(20),
    plano_novo VARCHAR(20),
    acesso_ate_anterior TIMESTAMP,
    acesso_ate_novo TIMESTAMP,
    origem VARCHAR(15) NOT NULL,
    motivo VARCHAR(500),
    registrado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_historico_origem CHECK (origem IN ('WEBHOOK', 'RECONCILIACAO', 'USUARIO', 'ADMIN', 'JOB', 'MIGRACAO'))
);
