-- ARENA-112: ofertas. No lançamento só o PRO mensal fica à venda (o anual foi adiado, ARENA-117;
-- o PREMIUM entra com os campeonatos, ARENA-120).
INSERT INTO plano_oferta (plano, periodicidade, meses, versao, valor, moeda, disponivel_venda, vigente_desde)
VALUES ('PRO', 'MENSAL', 1, 1, 19.90, 'BRL', TRUE, CURRENT_TIMESTAMP),
       ('PRO', 'ANUAL', 12, 1, 199.00, 'BRL', FALSE, NULL),
       ('PREMIUM', 'MENSAL', 1, 1, 59.90, 'BRL', FALSE, NULL);
