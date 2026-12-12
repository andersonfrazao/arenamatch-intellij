-- ARENA-110: liga/desliga da emissão automática da NFS-e pela API do Emissor Nacional.
-- Começa desligado: no lançamento as notas são emitidas no portal e importadas na tela.
INSERT INTO parametro_sistema (chave, valor, descricao)
VALUES ('NFSE_EMISSAO_AUTOMATICA', 'false',
        'Emite e cancela a NFS-e pela API do Emissor Nacional (true/false). So pode ser ligado com certificado configurado.')
ON CONFLICT (chave) DO NOTHING;
