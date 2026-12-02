-- ARENA-73: vínculo do adversário externo com o time que se cadastrou depois.
-- O vínculo é por adversário: os jogos que um time registrou contra ele passam a ser vistos pelo time
-- vinculado, que confirma, contesta ou marca como duplicado cada um. Nada é copiado: o registro continua
-- do time que o criou (autoria e dados originais). Jogos vinculados nunca entram no ranking oficial.

-- Código do convite: identifica "o adversário X do time A" no link e no cadastro.
-- Alfabeto sem caracteres ambíguos (0/O, 1/I/L).
ALTER TABLE adversario_externo
    ADD COLUMN codigo_convite VARCHAR(8),
    ADD COLUMN id_time_vinculado BIGINT REFERENCES time(id),
    ADD COLUMN vinculado_em TIMESTAMP;

DO $$
DECLARE
    adversario RECORD;
    codigo TEXT;
BEGIN
    FOR adversario IN SELECT id FROM adversario_externo LOOP
        LOOP
            SELECT string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', 1 + floor(random() * 31)::int, 1), '')
              INTO codigo
              FROM generate_series(1, 8);
            EXIT WHEN NOT EXISTS (SELECT 1 FROM adversario_externo WHERE codigo_convite = codigo);
        END LOOP;
        UPDATE adversario_externo SET codigo_convite = codigo WHERE id = adversario.id;
    END LOOP;
END $$;

ALTER TABLE adversario_externo
    ALTER COLUMN codigo_convite SET NOT NULL,
    ADD CONSTRAINT uk_adversario_externo_codigo_convite UNIQUE (codigo_convite),
    ADD CONSTRAINT ck_adversario_externo_vinculo_outro_time CHECK (id_time_vinculado <> id_time),
    ADD CONSTRAINT ck_adversario_externo_vinculado_em
        CHECK ((id_time_vinculado IS NULL) = (vinculado_em IS NULL));

CREATE INDEX idx_adversario_externo_vinculado ON adversario_externo(id_time_vinculado)
    WHERE id_time_vinculado IS NOT NULL;

-- Pedido de vínculo: o time de origem é o dono dos registros; o de destino é o time cadastrado, que
-- sempre aceita ou recusa. CONVITE = criado pelo código do convite; BUSCA = o dono escolheu o time.
CREATE SEQUENCE seq_solicitacao_vinculo START WITH 1 INCREMENT BY 1;

CREATE TABLE solicitacao_vinculo (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_solicitacao_vinculo'),
    id_time_origem BIGINT NOT NULL REFERENCES time(id),
    id_time_destino BIGINT NOT NULL REFERENCES time(id),
    origem VARCHAR(20) NOT NULL CHECK (origem IN ('CONVITE', 'BUSCA')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDENTE', 'ACEITA', 'RECUSADA', 'CANCELADA')),
    id_autor BIGINT NOT NULL REFERENCES usuario(id),
    criada_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    respondida_em TIMESTAMP,
    CHECK (id_time_origem <> id_time_destino),
    CHECK ((status = 'PENDENTE') = (respondida_em IS NULL))
);

CREATE INDEX idx_solicitacao_vinculo_destino ON solicitacao_vinculo(id_time_destino, status);
CREATE INDEX idx_solicitacao_vinculo_origem ON solicitacao_vinculo(id_time_origem, status);

-- Um pedido pode levar vários nomes do mesmo adversário ("União" e "União FC").
CREATE TABLE solicitacao_vinculo_adversario (
    id_solicitacao BIGINT NOT NULL REFERENCES solicitacao_vinculo(id),
    id_adversario BIGINT NOT NULL REFERENCES adversario_externo(id),
    PRIMARY KEY (id_solicitacao, id_adversario)
);

-- Resposta do time vinculado a cada jogo. Sem linha = ainda não revisado. DUPLICADA = o próprio time
-- vinculado também registrou o jogo; vale o registro dele e este não conta duas vezes.
CREATE TABLE reconhecimento_partida_externa (
    id_partida_externa BIGINT PRIMARY KEY REFERENCES partida_externa(id),
    id_time BIGINT NOT NULL REFERENCES time(id),
    situacao VARCHAR(20) NOT NULL CHECK (situacao IN ('CONFIRMADA', 'CONTESTADA', 'DUPLICADA')),
    motivo VARCHAR(300),
    id_partida_duplicada BIGINT REFERENCES partida_externa(id),
    respondido_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((situacao = 'DUPLICADA') = (id_partida_duplicada IS NOT NULL))
);

CREATE INDEX idx_reconhecimento_partida_externa_time ON reconhecimento_partida_externa(id_time, situacao);
