-- ARENA-119: liberação gradual da venda controlada pelo admin (Admin > Assinaturas > Venda), no banco.
-- Substitui as variáveis de ambiente PAGAMENTO_VENDA_HABILITADA e PAGAMENTO_USUARIOS_PILOTO.
INSERT INTO parametro_sistema (chave, valor, descricao)
VALUES ('PAGAMENTO_VENDA_HABILITADA', 'false',
        'Venda do PRO aberta para todos (true/false). Alterado em Admin > Assinaturas > Venda, que confere o gateway.')
ON CONFLICT (chave) DO NOTHING;

CREATE SEQUENCE seq_piloto_venda START WITH 1 INCREMENT BY 1;

-- Contas que veem a venda mesmo com ela fechada para todos.
CREATE TABLE piloto_venda (
    id BIGINT PRIMARY KEY DEFAULT nextval('seq_piloto_venda'),
    usuario_id BIGINT NOT NULL,
    incluido_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    incluido_por BIGINT,
    observacao VARCHAR(200),
    CONSTRAINT uk_piloto_venda_usuario UNIQUE (usuario_id),
    CONSTRAINT fk_piloto_venda_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_piloto_venda_incluido_por FOREIGN KEY (incluido_por) REFERENCES usuario (id)
);
