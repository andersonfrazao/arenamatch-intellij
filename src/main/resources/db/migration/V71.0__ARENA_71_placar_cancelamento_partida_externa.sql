-- ARENA-71: placar informado depois do registro e cancelamento de partidas externas.
-- O cancelamento não apaga o registro (histórico): só marca a data. Jogo cancelado
-- não ocupa mais o horário (conflito, busca e desafios) e não entra nos indicadores.
-- placar_informado_em registra quando o resultado foi lançado ou corrigido pelo próprio time.
ALTER TABLE partida_externa
    ADD COLUMN cancelada_em TIMESTAMP,
    ADD COLUMN placar_informado_em TIMESTAMP;

-- Placares lançados antes desta migration (no cadastro retroativo) recebem a data do registro.
UPDATE partida_externa SET placar_informado_em = criado_em WHERE gols_mandante IS NOT NULL;

-- As consultas de ocupação olham só os jogos ativos.
CREATE INDEX idx_partida_externa_ativa ON partida_externa(id_time, modalidade, data_hora_inicio)
    WHERE cancelada_em IS NULL;
