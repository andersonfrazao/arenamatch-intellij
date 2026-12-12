-- ARENA-112: índices. Os únicos parciais de assinatura impedem duas cobranças recorrentes por usuário.

-- No máximo uma assinatura vigente e uma em contratação por usuário.
CREATE UNIQUE INDEX uq_assinatura_vigente ON assinatura (usuario_id)
    WHERE estado IN ('ATIVA', 'EM_ATRASO', 'CANCELAMENTO_AGENDADO');
CREATE UNIQUE INDEX uq_assinatura_pendente ON assinatura (usuario_id) WHERE estado = 'PENDENTE';
CREATE UNIQUE INDEX uq_assinatura_contrato_externo ON assinatura (contrato_externo) WHERE contrato_externo IS NOT NULL;
CREATE INDEX ix_assinatura_estado ON assinatura (estado);

-- Uma oferta à venda por plano e periodicidade.
CREATE UNIQUE INDEX uq_plano_oferta_venda ON plano_oferta (plano, periodicidade) WHERE disponivel_venda;

CREATE UNIQUE INDEX uq_cobranca_ciclo ON cobranca (assinatura_id, sequencia) WHERE tipo = 'CICLO';
CREATE UNIQUE INDEX uq_cobranca_fatura_externa ON cobranca (fatura_externa) WHERE fatura_externa IS NOT NULL;
CREATE INDEX ix_cobranca_estado ON cobranca (estado);

CREATE INDEX ix_pagamento_cobranca_estado ON pagamento (cobranca_id, estado);

CREATE UNIQUE INDEX uq_ajuste_externo ON ajuste_pagamento (tipo, ajuste_externo) WHERE ajuste_externo IS NOT NULL;
CREATE INDEX ix_ajuste_pagamento ON ajuste_pagamento (pagamento_id);

CREATE UNIQUE INDEX uq_pedido_tipo ON pedido_cancelamento (assinatura_id, tipo) WHERE estado <> 'REVERTIDO';
CREATE INDEX ix_pedido_usuario ON pedido_cancelamento (usuario_id, tipo, recebido_em);

CREATE INDEX ix_concessao_usuario ON concessao_acesso (usuario_id, fim_em) WHERE revogada_em IS NULL;
CREATE INDEX ix_concessao_cobranca ON concessao_acesso (cobranca_id);

CREATE INDEX ix_evento_gateway_fila ON evento_gateway (estado, proxima_execucao_em);
CREATE INDEX ix_operacao_pendente_fila ON operacao_pendente (estado, proxima_execucao_em);

CREATE INDEX ix_historico_usuario ON historico_assinatura (usuario_id, registrado_em);
CREATE INDEX ix_historico_assinatura ON historico_assinatura (assinatura_id, registrado_em);

-- A projeção vencida é recalculada pelo job de vigência.
CREATE INDEX ix_usuario_data_expiracao ON usuario (data_expiracao) WHERE data_expiracao IS NOT NULL;
