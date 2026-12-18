-- ARENA-112: prazos da cobrança em parametro_sistema (nada fixo no código) e teste de 120 dias.
INSERT INTO parametro_sistema (chave, valor, descricao) VALUES
    ('DIAS_TOLERANCIA_PAGAMENTO', '3', 'Dias de tolerancia depois do vencimento antes do downgrade (o acesso vai ate o fim do ultimo dia).'),
    ('DIAS_VIGENCIA_PIX', '30', 'Dias de acesso concedidos por um pagamento do PRO mensal no Pix.'),
    ('DIAS_ARREPENDIMENTO', '7', 'Prazo de arrependimento da contratacao nova, contado da aprovacao do pagamento (ate o fim do ultimo dia).'),
    ('MESES_INTERVALO_ARREPENDIMENTO', '12', 'O arrependimento pode ser usado 1 vez dentro deste numero de meses.'),
    ('HORAS_EXPIRACAO_CHECKOUT', '24', 'Horas de validade do link de pagamento de uma contratacao.'),
    ('DIAS_AVISO_VENCIMENTO_PIX', '5,1', 'Dias antes do vencimento do Pix em que o lembrete e enviado (lista separada por virgula).'),
    ('MINUTOS_RECONCILIACAO', '15', 'Intervalo, em minutos, da reconciliacao rapida com o gateway de pagamento.')
ON CONFLICT (chave) DO NOTHING;

UPDATE parametro_sistema
   SET valor = '120',
       descricao = 'Quantidade de dias de teste (PRO e PREMIUM) concedidos no cadastro.'
 WHERE chave = 'DIAS_TRIAL';
