# ARENA-60 — Resumo das histórias da cobrança do PRO

Épico da cobrança do plano **PRO (R$ 19,90/mês)** pelo Mercado Pago, no cartão recorrente ou no Pix de 30 dias,
com nota fiscal de serviço (NFS-e). Nesta etapa, as duas integrações são **simuladas**:

- pagamento: `arenamatch.pagamento.gateway=simulado`;
- nota fiscal: `arenamatch.nfse.emissor=simulado`.

Para usar as integrações reais, basta configurar as credenciais em variável de ambiente. Nada disso fica no repositório.

Há uma branch por história, empilhadas nesta ordem:

`ARENA-121` → `ARENA-112` → `ARENA-113` → `ARENA-114` → `ARENA-115` → `ARENA-110` → `ARENA-116` → `ARENA-119` → `ARENA-122` → `ARENA-123`

Cada branch contém só o commit da sua história e passa nos testes sozinha. A última reúne tudo. Versão no login: **0.26.0** na ARENA-121 e **0.27.0** a partir da ARENA-112.

> Algumas partes do código ficaram em história diferente da prevista no título do Jira. O resumo abaixo descreve **o que está em cada branch**:
> - o Pix de 30 dias (H6, ARENA-116) entrou junto com o cartão na ARENA-113;
> - cancelamento, desistência e reativação (H4, ARENA-114) ficaram na ARENA-116.

## ARENA-121 — Perfil ADMIN exclusivo para administração (H0)

A conta ADMIN só administra e a conta de time só joga.

- **API:** `/api/admin/**` exige ADMIN, e o restante de `/api/**` exige REPRESENTANTE.
- **Acesso ao PRO:** o ADMIN perde o acesso grátis. O PRO vem só do plano, via `AssinaturaService`.
- **Perfil:** a tela admin não troca mais o perfil (devolve 400). Contas ADMIN são criadas direto no banco.
- **Telas do ADMIN:** só o painel administrativo, sem menu de jogos, sininho, chat nem barra inferior.

## ARENA-112 — Base da assinatura, teste de 120 dias e fim do PRO manual (H2)

- **Migrations V112.0–V112.5:** assinatura, cobrança, pagamento, períodos de acesso (`concessao_acesso`), eventos do gateway, fila de operações, histórico, ofertas, notas fiscais e parâmetros.
- **Projeção dos períodos:** plano, status e validade do usuário passam a ser calculados a partir dos períodos de acesso (`TRIAL`, `PAGAMENTO`, `TOLERANCIA`). Só o `ConcessaoAcessoService` grava esses campos.
- **Regras de acesso:**
  - o acesso pago exige data de expiração futura;
  - o teste padrão passa a ser de 120 dias;
  - os PROs manuais antigos podem ser migrados com `PAGAMENTO_MIGRACAO_TESTE_120`.
- **Tela admin:** deixa de alterar plano, status e validade.

## ARENA-113 — Integração com o Mercado Pago e contratação (H3)

- **Gateway:** a interface `GatewayPagamento` tem o simulado (padrão) e o Mercado Pago real, que só funciona com credenciais em variável de ambiente.
- **Contratação:** cartão recorrente ou Pix de 30 dias. Exige CPF (por causa da nota fiscal) e aceite dos termos.
- **Checkout e retorno:** checkout simulado e página de retorno. O retorno só consulta a situação: o acesso nunca é liberado pela URL de retorno.
- **Webhook:**
  - validação HMAC e caixa de eventos idempotente;
  - conferência de conta, ambiente, moeda e valor;
  - fila de operações (outbox);
  - reconciliação rápida e diária.

## ARENA-114 — Tela Minha assinatura (H4)

- **Situação:** mostra o plano e a origem do acesso (teste, pagamento ou tolerância) e os dados da assinatura.
- **Ações:** retomar um checkout pendente e pagar o próximo período no Pix.
- **Contratação:** o PRO pode ser contratado na própria tela, que também mostra o histórico de pagamentos.
- **Menu:** link "Minha assinatura" no menu Mais.

## ARENA-115 — Inadimplência com 3 dias de tolerância e página de planos (H5)

- **Job de vigência:** Pix vencido ou renovação recusada entram em atraso, com tolerância até 23:59:59 do 3º dia. Depois disso, a conta volta ao Básico sem apagar dados. Inclui lembretes do Pix.
- **Planos:** o preço vem da API, e "Assinar o PRO" só aparece com a venda aberta (`vendaDisponivel`).
- **Documentação:** `CLAUDE.md` e `docs/referencia-tecnica.md` atualizados com as regras de pagamento e os parâmetros novos.

## ARENA-110 — Nota fiscal de serviço (H10)

- **Notas devidas:** cada pagamento aprovado gera uma nota devida. Devolução, estorno ou contestação levam ao cancelamento da nota.
- **Parte A, pelo portal (admin → Notas fiscais):**
  - resumo, filtros e dados prontos para emitir no portal;
  - importação do XML/PDF emitido, com conferência;
  - importação do cancelamento;
  - reenvio do e-mail e downloads.
  - A leitura do XML é protegida contra XXE.
- **Parte B, automática:**
  - emissor simulado e fila de emissão;
  - e-mail com PDF e XML;
  - desligada por padrão (`NFSE_EMISSAO_AUTOMATICA`).
- **Cliente:** recebe a nota por e-mail (PDF e XML) quando ela é emitida ou importada. A tela Minha assinatura não mostra notas fiscais; o admin acompanha tudo em Admin → Notas fiscais.

## ARENA-116 — Cancelamento, desistência em 7 dias e reativação

- **Cancelamento:**
  - mostra uma prévia antes de confirmar;
  - para as novas cobranças e mantém o PRO até o fim do período pago;
  - se a assinatura estiver em atraso, encerra na hora;
  - gera protocolo `AM-AAAA-NNNNNN` e envia e-mail.
- **Desistência:** até o fim do 7º dia, com devolução. Vale só na primeira contratação e uma vez a cada 12 meses.
- **Reativação:** antes do fim do período. No Pix é na hora; no cartão exige nova autorização.

## ARENA-119 — Liberação da venda e monitoramento de pagamentos (H9)

- **Admin → Assinaturas:**
  - busca do usuário;
  - assinaturas, pagamentos, períodos de acesso e histórico;
  - "Reconciliar agora" e "Estender teste", com motivo obrigatório.
- **Aba Pendências:**
  - eventos com erro e operações atrasadas, com opção de reprocessar;
  - cancelamentos, divergências, contestações e atrasos;
  - indicadores da fila e das notas.
- **Aba Venda (liberação gradual):**
  - o admin abre ou fecha a venda para todos, com confirmação;
  - inclui e remove usuários piloto, que veem a contratação mesmo com a venda fechada;
  - tudo fica gravado no banco (`parametro_sistema` e tabela `piloto_venda`, migration `V119.0`), sem variável de ambiente nem reinício;
  - a tela não deixa abrir a venda com o gateway não pronto (simulado em produção ou Mercado Pago sem credenciais);
  - fechar a venda ou remover um piloto não afeta quem já assina.
- **Simulador do admin:** só existe com o gateway simulado.

## ARENA-122 — Cartão de crédito sem conta no Mercado Pago

- **Cartão na própria tela:** em Minha assinatura, o cartão é digitado no formulário do Mercado Pago (Card Payment Brick), sem sair do Arena Match. Os campos são do Mercado Pago; o Arena Match recebe só um token de uso único.
- **Assinatura já autorizada:** o contrato nasce `authorized` com o cartão, e a 1ª mensalidade é cobrada na hora (na reativação, só no fim do período pago). O acesso continua liberado só pelo pagamento confirmado.
- **Recusa na hora:** mensagem amigável na tela, que orienta a conferir o cartão e o e-mail ou pagar com Pix.
- **E-mail:** quem tem conta no Mercado Pago ou no Mercado Livre usa o e-mail dela; quem não tem usa o seu. Em 18/12/2026, o sandbox aprovou com comprador de teste e a produção aprovou com o e-mail da conta do pagador (com outro e-mail, recusou). Falta comprovar em produção alguém sem nenhuma conta.
- **Só crédito**, sem parcelamento. Nova variável `MP_PUBLIC_KEY` (chave pública, não é segredo).
- **Sem cobrança dupla:** um contrato de cartão já criado nunca é recriado.
- **Simulado:** "cartão de teste" aprovado ou recusado no lugar do formulário.

## ARENA-123 — Pix na nossa tela

- **Sem página do Mercado Pago:** "Gerar Pix" cria o pagamento direto no Mercado Pago (`POST /v1/payments`, `payment_method_id=pix`) e abre a página "Pagamento via Pix" (`pagamento-pix.xhtml?ref=<cobrança>`), com o QR Code, o código copia e cola, o botão "Copiar código", o valor e a validade.
- **Confirmação:** a página consulta a situação a cada 5 s (até 30 min) e mostra "Pagamento confirmado" quando o pagamento chega. O acesso continua liberado só pelo pagamento confirmado (webhook ou sincronização).
- **Mesmo código:** o código e o QR Code ficam na cobrança (migration `V123.0`). Sair e voltar mostra o mesmo Pix enquanto ele valer; vencido, a página orienta a gerar outro.
- **Vale para a contratação e para o próximo período.**
- **Simulado:** código fictício e link "Simular o pagamento".
- **Pré-requisito em produção:** chave Pix cadastrada na conta PJ do Mercado Pago. O sandbox não cria Pix com as credenciais das contas de teste ("Unauthorized use of live credentials").

## Fora desta entrega

| História | Assunto |
|---|---|
| ARENA-108 / ARENA-109 | Análise e especificação (base das decisões acima) |
| ARENA-111 | Spike no sandbox do Mercado Pago (contas de teste e credenciais reais) |
| ARENA-117 | Plano anual de R$ 199,00 (futura) |
| ARENA-118 | Ajustes no app |
| ARENA-120 | Venda do PREMIUM e upgrade do PRO, junto com os campeonatos |

## Antes do deploy

1. **Abrir a venda:** em Admin → Assinaturas → Venda, primeiro para alguns pilotos e depois para todos.
2. **Usuários antigos com PRO:** conferir quem tem PRO/PREMIUM sem `data_expiracao` futura. Na primeira subida, ligar `PAGAMENTO_MIGRACAO_TESTE_120=true`.
3. **Textos legais:** termos, privacidade, FAQ e planos ainda dependem de validação jurídica.
4. **Mercado Pago real:** precisa das credenciais em variável de ambiente (`MP_ACCESS_TOKEN`, `MP_PUBLIC_KEY`, `MP_WEBHOOK_SECRET`, `MP_CONTA_RECEBEDORA`) e de uma URL pública para o webhook.
