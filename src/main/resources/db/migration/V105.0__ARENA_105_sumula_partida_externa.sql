-- ARENA-105: escalação e súmula também para os jogos registrados pelo próprio time (partida_externa).
-- A gestão passa a apontar para exatamente uma origem: a partida do app OU o jogo registrado.
-- Nada disso entra no ranking oficial (que continua lendo só a tabela partida).

ALTER TABLE gestao_partida ALTER COLUMN id_partida DROP NOT NULL;

ALTER TABLE gestao_partida ADD COLUMN id_partida_externa BIGINT REFERENCES partida_externa(id);

ALTER TABLE gestao_partida ADD CONSTRAINT ck_gestao_origem
    CHECK (num_nonnulls(id_partida, id_partida_externa) = 1);

ALTER TABLE gestao_partida ADD CONSTRAINT uk_gestao_partida_externa_time
    UNIQUE (id_partida_externa, id_time);

CREATE INDEX idx_gestao_partida_externa ON gestao_partida (id_partida_externa);

-- Gol contra do adversário: no jogo registrado o adversário não é um time do app,
-- então id_adversario fica vazio (o adversário é o da partida_externa).
ALTER TABLE evento_sumula DROP CONSTRAINT ck_evento_origem;

ALTER TABLE evento_sumula ADD CONSTRAINT ck_evento_origem CHECK (
    (tipo = 'GOL_CONTRA' AND id_participacao IS NULL)
    OR
    (tipo <> 'GOL_CONTRA' AND id_participacao IS NOT NULL AND id_adversario IS NULL)
);
