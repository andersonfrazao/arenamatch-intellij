# Frontend mobile first — convenções (ARENA-87)

Base criada na ARENA-88. Vale para toda tela nova ou migrada do Arena Match (navegador e app Android via WebView).
Paleta e regras gerais de UI: `CLAUDE.md` (seções "Paleta de cores" e "Regras de layout e componentes").

## 1. Dependências e ordem de carregamento

| Recurso | Versão | Onde |
|---|---|---|
| Tema PrimeFaces | arya (PrimeFaces 14 via JoinFaces 5.3.4) | automático (`joinfaces.primefaces.theme`) |
| `css/tokens.css` | — | `<h:outputStylesheet library="css" name="tokens.css"/>` |
| `css/styles.css` | — | `<h:outputStylesheet library="css" name="styles.css"/>`, sempre depois de `tokens.css` |
| PrimeFlex | **3.3.1** (`primeflex.min.css`, unpkg) | `<link>` no head |
| Font Awesome | **6.4.0** (`all.min.css`, cdnjs) | `<link>` no head |

- Não carregar outra versão de PrimeFlex/Font Awesome nem outra biblioteca de CSS ou ícones.
- O tema arya entra antes dos recursos `h:outputStylesheet`; por isso as sobrescritas de `styles.css` vencem o tema com o escopo `.am-ui` (ver item 4) sem `!important`.
- Viewport padrão: `<meta name="viewport" content="width=device-width, initial-scale=1.0"/>`. **Não** usar `maximum-scale` nem `user-scalable=0`: o usuário precisa conseguir ampliar a tela. Os campos usam 16px, o que evita o zoom automático do iOS ao focar.
- O layout autenticado usa `viewport-fit=cover` (ARENA-89), com as áreas seguras tratadas pelos tokens `--am-safe-*`. Uma página que adotar `viewport-fit=cover` precisa aplicar esses tokens nos elementos fixos e nas bordas.
- O layout autenticado carrega ainda `css/layout.css` (depois de `styles.css`) e `js/layout.js`.
- **Versão dos recursos (ARENA-99):** o Mojarra serve `h:outputStylesheet`/`h:outputScript`/`#{resource[...]}` com cache de 7 dias. `VersaoRecursoResourceHandler` (registrado em `META-INF/faces-config.xml`) acrescenta `v=<subida da aplicação>` às bibliotecas `css`, `js` e `images`, então cada implantação troca a URL. Os `<script src="...js/x.js?v=NN">` diretos continuam com a versão manual da história; os arquivos estáticos servidos pelo Spring já saem com `no-cache`.

## 2. Breakpoints

O CSS fora de media query é o do **celular, a partir de 320px**. Telas maiores são ampliadas com `min-width`, nos mesmos pontos do PrimeFlex, para que `sm:`, `md:`, `lg:` e `xl:` dos utilitários e o CSS próprio mudem juntos:

| Nome | min-width | Uso típico |
|---|---|---|
| (base) | 0 | celular, 320–575px |
| `sm` | 576px | celular grande/horizontal: ações lado a lado, growl à direita |
| `md` | 768px | tablet: formulários em 2 colunas |
| `lg` | 992px | desktop: sidebar, 3 colunas, fundo fixo |
| `xl` | 1200px | desktop largo |

Larguras de validação: 320, 360, 390, 430, 768, 1024 e 1440 CSS px, mais uma orientação horizontal de celular.

Os breakpoints legados migram para essa escala na história de cada tela. O `991px` do antigo `styles.css` saiu na ARENA-88. O `980px`/`420px` do layout foi trocado por `lg` (992px) na ARENA-89.

### Exceções permitidas (fora do padrão min-width de largura)

| Consulta | Uso |
|---|---|
| `(hover: hover) and (pointer: fine)` | Só para **reduzir** densidade com mouse em telas largas (`--am-control-height` volta a 2.357rem a partir de `lg`) e para efeitos de hover. Nunca para esconder conteúdo. |
| `prefers-reduced-motion: reduce` | Desliga animações e transições (regra global em `styles.css`). |
| `max-height` / `orientation` | Ajustes de altura (ex.: sidebar em notebooks baixos, teclado aberto, celular na horizontal). Registrar o motivo no comentário da regra. |

## 3. Tokens (`css/tokens.css`)

Prefixo `--am-`. Cores seguem a paleta oficial; ao precisar de cor nova, reutilize um token.

- Cores: `--am-color-*` (superfície, texto, marca, estados), `--am-public-*` (páginas públicas), `--am-agenda-*` (legenda da agenda).
- Tipografia: `--am-font-size-{xs,sm,md,lg,xl,2xl}` (os maiores são fluidos com `clamp`), `--am-font-size-input` (≥16px).
- Espaço: `--am-space-{1..8}`, `--am-gutter` (16px no celular → 32px no desktop), `--am-container-{max,narrow,reading}`.
- Raios: `--am-radius-sm` 8px (botões), `-md` 12px (cards), `-lg` 16px (modais/cards grandes), `-pill`.
- Interação: `--am-touch-target` 44px, `--am-control-height`, `--am-focus-ring` (3px `#65d7ff`).
- Áreas seguras: `--am-safe-{top,right,bottom,left}`.

## 4. Componentes PrimeFaces — escopo `.am-ui`

Toda página que consome a base declara `<h:body styleClass="am-ui">` (hoje: `layout.xhtml`, `login.xhtml`, `privacidade.xhtml`). Dentro desse escopo:

- **Botões** (`.ui-button`): altura mínima de 44px no toque, rótulo que quebra linha em vez de vazar, botão só com ícone com largura mínima de 44px.
- **Campos** (`.ui-inputfield`, `.ui-selectonemenu`, `.ui-inputtextarea`): `max-width: 100%`, fonte de 16px, altura de 44px, foco em ciano e erro em vermelho. Itens das listas do selectOneMenu/autocomplete com 44px.
- **Diálogos**: nunca mais largos que a tela (`width` do `p:dialog` continua valendo até o limite); conteúdo rola dentro do diálogo; botão fechar com 44px; rodapé com ações que quebram linha.
- **Growl/mensagens**: growl ocupa a largura do celular e volta ao canto direito a partir de `sm`; textos longos quebram. O z-index continua com o PrimeFaces. O "x" do `p:messages closable="true"` tem 44px (ARENA-99; o tema usa 32px).

Páginas ainda não migradas que não têm `.am-ui` (ex.: `ativar-conta`, `recuperar-senha`) recebem a base na própria história (ARENA-90).

## 5. Classes compartilhadas (`css/styles.css`)

| Classe | Uso |
|---|---|
| `am-container` (`--narrow`, `--reading`) | Largura máxima + gutter lateral fluido |
| `am-stack` / `am-cluster` | Pilha vertical / grupo que quebra linha, com `gap` |
| `am-actions` (`--inline`, `--end`, `--between`) | Grupo de botões: empilhado e com largura total no celular, em linha a partir de `sm`. `--inline` mantém em linha também no celular (ações curtas) |
| `am-card` (`--elevated`, `--accent`), `am-card-title` | Superfície glass. `--accent` adiciona a faixa ciano no topo (login, termos) |
| `am-form-grid` (`--2`, `--3`), `am-field`, `am-field-label`, `am-field-hint`, `am-field-error`, `am-field--full` | Formulário de 1 coluna no celular, 2 a partir de `md`, 3 a partir de `lg` |
| `am-alert` (`--success`, `--warning`, `--danger`) | Mensagem de estado fixa na página. Texto claro; cor do estado na borda, fundo e ícone. Usar `role="status"` ou `role="alert"` |
| `am-empty`, `am-loading` | Estado vazio e carregamento |
| `am-chip` (`--success`, `--warning`, `--danger`, `--info`) | Etiquetas de status |
| `am-touch` | Área de toque de 44px para links/ícones próprios |
| `am-scroll-x` | Faixa com rolagem horizontal própria (abas, filtros, chips) |
| `am-text-break`, `am-truncate`, `am-clamp-2` | Conteúdo extenso: quebrar, cortar com reticências (exige acesso ao texto completo, ex.: `title` ou tela de detalhe), limitar a 2 linhas |
| `am-sr-only`, `am-skip-link` | Acessibilidade |

Utilitários legados mantidos para páginas ainda não migradas: `text-neon`, `bg-glass`, `rounded-btn`, `borda-liga-*`, `dot.liga`.
Removidas por não terem uso: `.navbar`, `.logo`, `.app-container`, `.sidebar-new`, `.content-new`, `.nav-item`, `.bottom-nav`.

## 5.1 Layout autenticado (`css/layout.css`, `js/layout.js`)

- **Abaixo de 992px:** coluna única. O cabeçalho rola junto com a página, para não ocupar altura fixa no celular, e a barra inferior fica fixa (Agenda, Buscar, Ranking, Chat e **Mais**). O "Mais" (ARENA-105) é um `<button>` com `aria-expanded` que abre o painel `#amMaisPainel` logo acima da barra; fecha com Esc, com o "x", tocando fora ou ao escolher um item (`js/layout.js`). Some a partir de `lg`, onde a sidebar mostra a mesma hierarquia abaixo de Agenda, Buscar, Ranking e Chat.
- **Menu em hierarquia (ARENA-105, `WEB-INF/template/menu-recursos.xhtml`, classes `am-menu-*`):** usado no "Mais" e na sidebar. Plano › funcionalidade › subitens: **Recursos PRO** (Gestão do Time: Jogadores, Partidas, Estatísticas; Desempenho: Ranking geral, Meu Scout), **Recursos PREMIUM** (Campeonatos, "Em breve") e **Conta e suporte** (Vínculos, Meus Dados, Fale Conosco, Admin e, no celular, Sair). Ao lado do plano: "Ativado" (verde), "Em teste" (amarelo, Trial) ou "Bloqueado" com cadeado. Sem acesso, os subitens aparecem esmaecidos e sem link (`aria-disabled`): tocar não faz nada. Recurso que ainda não existe mostra "Em breve" e nunca é link. O estado vem de `SessaoBean.getEstadoRecursosPro()`/`isPremiumAtivo()` (só apresentação). Na horizontal, o painel ocupa a largura e os grupos ficam em duas colunas.
- **A partir de `lg`:** sidebar de 280px e cabeçalho fixo no topo.
- **Espaço da barra inferior:** a área de conteúdo já reserva `--am-bottom-nav-space` (altura da barra + safe area + folga), e o `html` tem `scroll-padding-bottom` com o mesmo valor. Páginas **não** devem somar `padding-bottom` próprio para a barra.
- **Teclado virtual:** enquanto um campo de texto está focado, o `js/layout.js` aplica `html.am-editando` e a barra inferior sai da frente do campo.
- **Barra inferior com zoom:** com zoom ou fonte ampliada, os itens mantêm 44px de largura e a barra passa a rolar na horizontal, então nenhum item some.
- **Painel de notificações:** o sino é um `<button>` com `aria-expanded`; o painel fecha com Esc ou com o botão fechar. O estado aberto é mantido quando `painelNotificacoesGlobais` é recriado por Ajax/WebSocket.
- **Exceções registradas:**
  - `(min-width: 992px) and (max-height: 760px)` compacta a sidebar.
  - `(orientation: landscape) and (max-height: 480px)` usa a barra inferior baixa, com ícone e rótulo lado a lado.
- **Camadas:** cabeçalho 90, sidebar 100, barra inferior 999. Diálogos e growl ficam a partir de 1000 (PrimeFaces). O banner de analytics usa 2000.

## 5.2 Páginas de acesso (`css/acesso.css`, `css/login-publico.css`)

Login, ativação e recuperação de senha (ARENA-90):

- **Cabeçalho compartilhado:** `WEB-INF/template/cabecalho-acesso.xhtml` traz logo, menu e "Saiba mais", e carrega `js/login-publico.js`.
  - **Abaixo de `lg`:** menu recolhido em botão de 44px. Ele fecha com Esc, ao tocar fora ou ao sair pelo Tab, e o cabeçalho rola com a página.
  - **A partir de `lg`:** menu em linha e cabeçalho fixo.
- **Cartão:** `.acesso-card` com `am-card am-card--elevated am-card--accent`. No celular começa no topo; a partir de `md` fica centralizado.
- **Mensagens:** erros e avisos vão em `p:messages` dentro do cartão, não em growl, para não cobrir o título nem o campo.
- **Ação principal:** `p:commandButton` com `.acesso-cta` (52px). Ser um botão de envio permite enviar o formulário pela tecla "Ir"/Enter do teclado.
- **Teclado do celular**, por atributos passthrough (`xmlns:pt`):
  - e-mail: `type="email"`, `autocomplete` e `autocapitalize="none"`;
  - código: `inputmode="numeric"` e `autocomplete="one-time-code"`;
  - senha: `autocomplete="current-password"` ou `"new-password"`.
- **Exceção registrada:** `(max-height: 520px)` compacta o topo do cartão (teclado aberto ou celular na horizontal).
- **Campos de senha:** a área de toque de 44px do mostrar/ocultar senha (`toggleMask`) vale para todas as páginas `.am-ui` (`styles.css`).

## 5.3 Cadastro e edição do time (`css/cadastro.css`, `js/cadastro.js`)

Assistente de três etapas (ARENA-91):

- **Estrutura:** um `am-card` com cabeçalho, corpo e rodapé. O cabeçalho traz o indicador de etapas: uma `ol` com `aria-current="step"`, cujos rótulos ficam em caixa normal no celular e em caixa alta a partir de 576px. O rodapé tem Voltar/Próximo, que dividem a largura no celular.
- **Visitante:** vê o mesmo cabeçalho público das páginas de acesso (`cabecalho-acesso.xhtml`) e um `h1` no cartão. O `.am-layout-login` deixou de centralizar verticalmente: o conteúdo começa no topo.
- **Usuário logado:** a página define `tituloPagina` ("Meus dados") para a barra superior.
- **Campos:** `am-form-grid am-form-grid--2` (uma coluna no celular, duas a partir de 768px), `am-field` e rótulos `p:outputLabel` ligados por `for`.
- **Teclado:** CPF, CEP e horários abrem o teclado numérico; o celular abre o de telefone e a taxa, o decimal. Os campos usam `autocomplete` quando há um valor padrão.
- **Mensagens flutuantes:**
  - Todas as mensagens do cadastro vão para um `p:growl` (`formCadastro:msgs`, 12 s), que fica no topo da tela: navegação entre etapas, CEP/GPS, escudo, horários, finalização e desativação.
  - **Por quê:** na homologação com o usuário, mensagens dentro da página (no fim da etapa ou abaixo do botão) exigiam rolar para descobrir o erro, e quem não conhece o sistema achava que a tela tinha travado.
  - Quando a validação falha e o primeiro campo com erro está fora da tela, `js/cadastro.js` o traz para o meio da tela, sem focar (o teclado não abre por cima do aviso).
  - Mensagens de campo obrigatório têm resumo igual ao detalhe; o script esconde o detalhe repetido.
  - Na etapa Time, a falta de endereço também repete a mensagem junto da luneta (`#cadCepAviso`), que continua visível depois que o aviso flutuante some.
  - Quando a etapa muda, a página volta ao topo do cartão e o foco vai para o título da etapa.
- **Horários configurados:** lista em cartões (`ul`) no lugar da tabela com reflow. A lixeira tem 44px, fica sempre visível e tem `aria-label` com dia e horário (cenário do ARENA-32).
- **Dias da semana:** 4 colunas no celular e 7 a partir de 576px, todos com 44px.
- **Mando de campo:** no PF 14, o `p:selectOneRadio layout="pageDirection"` não gera tabela. Ele gera `div.ui-g > div.ui-g-12`, com 0.5em de padding. O CSS deixa cada célula em `display:flex` (rádio + rótulo de 44px) e zera o padding.
- **Rótulos:** `p:outputLabel` herda 1rem do `.ui-widget`; `legend` e `span` com `am-field-label` ficariam com 14px. Em `.cad`, todos os rótulos usam `--am-font-size-md`.

## 5.4 Busca de adversários (`css/busca.css`)

`busca-time.xhtml` (ARENA-92):

- **Filtros:** começam em uma coluna. São 2 colunas a partir de 576px e, a partir de 1200px, uma faixa de 4 colunas com a distância e o Buscar na segunda linha.
  - **Ordem:** os campos obrigatórios (data e modalidade) vêm primeiro.
  - **Data:** o campo é só leitura (`readonlyInput`) e é escolhido pelo calendário, que não abre o teclado no celular.
  - **Busca:** Enter executa a busca (`p:defaultCommand`).
  - **Distância:** a alça do slider tem 28px.
- **Resultados:** o `p:dataView` do PF 14 renderiza uma única linha `.ui-dataview-content > .ui-dataview-row.ui-g` (flex) com todos os cartões. Essa linha vira CSS grid (sem o clearfix `::before/::after`, que viraria célula vazia) com uma coluna no celular e `repeat(auto-fill, minmax(19rem, 1fr))` a partir de 576px, no lugar das regras 50%/100% por `max-width`.
- **Contêiner `dataView`:** os updates continuam mirando `dataView`, que agora é um `h:panelGroup` com o estado vazio, a contagem de resultados e o `p:dataView` (`listaResultados`).
- **Paginação:** anterior, 3 páginas e próxima, com botões de 44px; a barra só aparece quando há mais de uma página.
- **Cartão:** identidade com o nome em até 3 linhas, distância, chips de modalidade e categoria, e uma lista de dados comparáveis (`dl`) com horário, mando, taxa e histórico.
  - Ações: convite enviado ou recebido em `am-alert`. Os botões ficam lado a lado quando cabem (mínimo de 9rem) e empilham no celular.
  - Revisão do desafio: adversário, modalidade, categoria e data, mensagem com rótulo, e Não/Enviar.
- **Mensagens:** a página mantém o `p:growl`. Como as ações acontecem dentro de cartões da lista, o growl fixo no topo continua visível em qualquer ponto da rolagem. O estado do convite também aparece no próprio cartão.
- **`busca.xhtml`:** entrada legada sem link no sistema, com filtros antigos e um "Desafiar" sem ação. Passou a redirecionar para `busca-time.xhtml` (`f:viewAction`).

## 5.5 Agenda (`css/agenda.css`, `js/agenda.js`)

`minha-agenda.xhtml` (ARENA-93):

- **Calendário:** 15 dias em 5 colunas x 3 linhas, em qualquer largura.
  - **Container query:** o calendário usa `container: agenda-calendario / inline-size`. Os rótulos dos dias (Jogo, Pendente, Placar...) aparecem quando o próprio calendário tem pelo menos 30rem.
  - **Abaixo disso:** no celular e na coluna estreita do desktop ficam as marcas coloridas. Os rótulos continuam no HTML, visualmente ocultos, para leitores de tela.
  - **Dia selecionado:** anel branco, distinto das cores de estado, e `aria-current`.
- **Desktop ≥1200px:** calendário fixo (`sticky`) à esquerda e detalhes do dia à direita.
- **Eventos:** cartão com status, título ou confronto, chips, `dl` de dados (horário, local, distância, taxa), recado e ações. A cor do estado fica na borda e no rótulo, via variáveis `--agenda-tom*`.
- **Placar:**
  - A entrada de gols serve tanto ao placar pendente quanto à disputa, com `p:outputLabel` ligado a cada campo.
  - O envio usa `process="@this placarEntrada"`. Os campos de todos os jogos do dia gravam na mesma propriedade do bean, e com `@form` um jogo vazio sobrescrevia os gols informados em outro.
- **Mensagens:** só o growl global (`:globalForm:msgs`). Várias ações atualizam `painelNotificacoesGlobais`, que envolve a página, e o growl próprio da página mostrava as mensagens em dobro.
  - Erros da carga inicial aparecem num `p:messages` renderizado apenas fora de postback.
- **Foco:** `agenda.js` devolve o foco ao mesmo elemento após cada AJAX. Se o elemento sumiu, ele vai para o dia selecionado ou para o título dos detalhes.
  - O painel "Jogos marcados" é um `button` com `aria-expanded` e fecha com Esc.
- **Jogos marcados:** lista simples, uma linha por jogo (data e hora | confronto e modalidade | seta), sem escudos. A linha inteira (mín. 44px) chama `selecionarDiaDoJogo`, que abre o dia no calendário e nos detalhes. Pedido do usuário após a homologação (lista mais simples que os cartões com escudo).
- **Flyer:** os botões ficam no rodapé do diálogo, sempre visíveis, e a prévia (4:5) limita a altura à viewport.
  - "Compartilhar" aparece só quando `navigator.canShare({files})` aceita a imagem.
  - Ao fechar, o foco volta a "Gerar flyer".

## 5.6 Chat (`css/chat.css`, `js/chat.js`)

`chat.xhtml` (ARENA-94):

- **Celular (< 768px):** mostra a caixa de entrada **ou** a conversa.
  - **Tela cheia:** a conversa aberta é `position: fixed`, com topo e altura vindos do `visualViewport` (`--chat-vv-topo`, `--chat-vv-altura`, calculados por `chat.js`). Assim o campo e o botão de envio ficam acima do teclado, também com o teclado aberto e na horizontal. Sem JS, vale `100dvh`.
  - **Bloqueio de rolagem:** `html.chat-tela-cheia` impede a página de rolar por trás.
  - **Voltar:** botão de 44px ou Esc.
- **≥768px:** os dois painéis lado a lado, com altura da tela (desconta a barra inferior abaixo de 992px e o cabeçalho fixo acima).
- **Atualizações parciais:**
  - Abrir ou voltar recria o bloco `chat`.
  - Mensagem nova (WebSocket) e envio recriam só `chatCabecalho`, `chatMensagens` e a inbox. O campo de digitação não é recriado: o texto e o teclado continuam.
  - **Rascunho:** fica no `sessionStorage` por conversa. Quando `painelNotificacoesGlobais` recria a página, o rascunho e o foco voltam ao campo.
- **Rolagem:**
  - O contêiner de rolagem fica fora da área atualizada, então a posição de leitura se mantém.
  - Só desce sozinho se o leitor já estava no fim. Caso contrário, mostra o botão "Novas mensagens".
- **WebSocket:**
  - Uma única conexão, com inscrição na sala da conversa aberta, sincronizada pelos atributos `data-conversa-*`.
  - Reconecta com espera progressiva e, ao reconectar, ao voltar do segundo plano ou ao recuperar a rede, busca o que chegou nesse intervalo.
  - O estado da conexão aparece no cabeçalho (`role="status"`).
- **Envio:**
  - Enter envia só com teclado físico (`hover: hover` e `pointer: fine`). No celular, Enter quebra a linha.
  - Tocar no botão não tira o foco do campo.
  - O campo cresce até 8rem.
- **Segurança:** o texto das mensagens agora é escapado (antes `escape="false"`, um XSS armazenado). As quebras de linha aparecem por `white-space: pre-wrap`.

## 5.7 Desempenho (`css/desempenho.css`, `js/desempenho.js`)

`ranking.xhtml` e `adversario-detalhes.xhtml` (ARENA-95) compartilham o módulo `dsp-`:

- **Acesso:** sem acesso completo (`sessaoBean.acessoCompleto`: ADMIN, PRO/PREMIUM pago ou teste válido), a página mostra só o cartão `dsp-bloqueado`; modalidade e abas não aparecem.
- **Controles:** a modalidade e as abas ficam fora da área atualizada. A troca atualiza só `abas` e `painelDesempenho`, sinaliza carregamento com `aria-busy` e devolve o foco à aba.
- **Ranking:** tabela HTML semântica (`caption`, `th scope`, `abbr`) dentro de `am-table-scroll`.
  - Abaixo de 576px, Pos e Time ficam fixos (sticky), o escudo some e o nome quebra em linhas. As estatísticas rolam no próprio contêiner, com dica "Deslize a tabela" exibida só quando há colunas escondidas.
  - O time do usuário é destacado ("Seu time"). Uma legenda (`details`) explica as abreviações.
- **Métricas:** `dl.dsp-metricas` com 4 colunas no celular (3 para o confronto) e todas em uma linha a partir de 768px (8 métricas a partir de 1200px).
- **Jogos:** cartões com resultado V/E/D (texto completo para leitor de tela), data e "placar contra adversário". "Carregar mais" leva o foco ao primeiro jogo novo e anuncia a quantidade.
- **Erro de carga:** `RankingBean.erroCarga` mostra `am-alert--danger` com "Tentar novamente" em vez de quebrar a página.
- **Adversário:** sem growl próprio (usa o global). Desafio com rótulo no campo, ação principal no alcance do polegar e foco gerenciado ao abrir, cancelar e enviar. A partir de 1200px, confronto e resultados ficam lado a lado.

## 5.8 Páginas públicas (`css/institucional.css`, `guia-publico.css`, `amistosos.css`, `analytics.css`)

`index`, `como-funciona`, `encontrar-times-futebol-amador`, `planos` (ARENA-100) e `privacidade` (ARENA-97) têm CSS próprio, sem PrimeFaces e sem os tokens `--am-*`, mas com os mesmos breakpoints (576/768/992/1200) e escrito mobile first:

- **Cabeçalho:** abaixo de 992px o menu fica recolhido (`js/menu-publico.js`), que fecha com Esc, ao escolher um link, ao tocar fora, ao sair com Tab e ao ir para o desktop. Sem JS, os links quebram em linhas abaixo da marca. "Entrar" e "Criar conta" ficam visíveis em todas as larguras (ARENA-100). Para caberem em 320px, o logo encolhe até 88px e os espaçamentos ficam compactos abaixo de 576px.
- **Âncoras:** `menu-publico.js` mede o cabeçalho e publica `--site-header-h`; o `scroll-padding-top` e os índices laterais (sticky) usam esse valor, em vez de alturas fixas por breakpoint.
- **Safe area:** `viewport-fit=cover`, com as laterais do contêiner, o menu, o rodapé e o banner de consentimento respeitando `env(safe-area-inset-*)`.
- **Grades:** funcionalidades e planos em 1 coluna, 2 a partir de 768px (o terceiro cartão ocupa a linha) e 3 a partir de 992px. Guia e amistosos com índice acima do texto no celular e lateral a partir de 992px.
- **Toque:** links de texto, itens do FAQ, rodapé e índices com 44px; textos de apoio com no mínimo 11–12px.
- **Privacidade:** usa o cabeçalho e o rodapé públicos (antes era uma página isolada com PrimeFlex e `<style>`). O texto legal não mudou.
- **Consentimento:** painel na base da tela no celular e cartão no canto a partir de 576px; rola por dentro em telas baixas. Após a escolha, o foco vai para "Cookies de estatísticas" no rodapé; reaberto, Esc fecha mantendo a escolha.
- **Capturas do guia:** cada imagem é um link para o arquivo em tamanho real ("Ampliar"). As capturas ainda são anteriores às telas migradas e precisam ser refeitas com o app em execução.

## 5.9 Administração, início e fale conosco (`css/admin.css`, `dashboard.css`, `suporte.css`)

ARENA-98. Prefixos `adm-`, `dsh-` e `sup-`; sem `<style>` nas páginas e sem growl local.

- **Mensagens junto da ação:** cada ação atualiza só o próprio painel e mostra um `p:messages` filtrado pela origem (`param['jakarta.faces.source']`). Em lista (`ui:repeat`), o botão envia um `f:param` com a chave da linha, e a mensagem aparece só nela (parâmetros do admin).
- **Admin, usuários:** uma única lista de cartões com pares rótulo/valor (`dl`). Ela substitui a tabela de 820px e a segunda lista que só aparecia abaixo de 700px. Fica em 1 coluna no celular e 2 a partir de 768px; a partir de 1200px, a edição fica ao lado (sticky). "Editar", "Buscar" e "Fechar" levam o foco ao título correspondente (`js/admin.js`). Enter na busca aciona "Buscar" (`p:defaultCommand` com `scope`).
- **Admin, parâmetros:** um cartão por parâmetro, com rótulo associado ao valor; chave, descrição e valor ficam em linha a partir de 992px.
- **Início:** o título vai para o cabeçalho do layout (antes havia dois `h1`). O administrador vê o atalho da administração em vez do cartão do time, e uma falha de carga mostra aviso com "Tentar novamente". As ligas em alta viram lista (antes `p:dataTable`), legível em 320px com nomes longos. No período de teste aparecem os dias restantes, em texto. A barra de progresso foi retirada na ARENA-99: a duração do teste é o parâmetro `DIAS_TRIAL` (90 dias por padrão) e não chega a esta tela.
- **Fale conosco:** "Assunto" e "Mensagem" só são obrigatórios no envio. Assim, a troca de assunto (AJAX) guarda o texto já digitado; antes, o `update="@form"` o apagava. A exclusão pendente mostra aviso com "Ver confirmação"; depois de confirmada, um alerta lembra o efeito. No diálogo, o foco começa em "Cancelar" e as ações ficam empilhadas no celular.

## 5.10 Homologação (ARENA-99)

Homologação com a aplicação real, em todas as larguras e com fluxos de ponta a ponta. Matriz de cobertura, defeitos e achados: `docs/homologacao-mobile-first.md`. Correções feitas nesta história:

- **Admin:** o "Editar" dentro do `ui:repeat` usa ids absolutos no `update` (o relativo quebrava a lista).
- **Agenda:** o dia aberto continua aberto depois das ações.
- **Ranking:** abre na modalidade do time.
- **Fale conosco:** o foco volta ao assunto ao cancelar a exclusão.
- **Busca:** sem a faixa vazia do `p:dataView`.
- **Chat:** fundo opaco em tela cheia.
- **Início:** sem a barra de teste de 15 dias.
- **Cadastro:** mensagens de regra sem o status HTTP.
- **Login:** `h1` e acentos da etapa do código de administrador.

## 5.11 Registro de jogo combinado fora do Arena Match (ARENA-70)

`registrar-jogo.xhtml` (`css/partidas-externas.css`, prefixo `registro-jogo-`, e `js/registro-jogo.js`). A ARENA-70 começou antes do mobile first. As telas foram refeitas neste padrão depois do merge da `main`.

- **Formulário:** um `am-card` com até 48rem, `am-form-grid--2` (uma coluna no celular, duas a partir de 768px). Início e fim ficam lado a lado em qualquer largura. A data usa `p:datePicker` só leitura com botão, como na busca. Os horários usam `p:inputMask` 99:99 com teclado numérico; a taxa abre o teclado decimal.
- **Mando:** vem do cadastro do time e aparece como texto ("joga como visitante"), não como campo. O rótulo do adversário mostra o mando dele.
- **Obrigatórios e dia da semana:** só adversário, modalidade, categoria e data. O `p:datePicker` bloqueia os dias fora da agenda do cadastro (`disabledDays`, recalculado por Ajax ao trocar modalidade ou categoria) e a dica abaixo dele lista os dias do time, em amarelo (`registro-jogo-aviso`) quando a data recebida (ex.: da busca) não serve. O `required` dos campos usa `#{not empty param['formRegistroJogo:salvar']}`, para valer só no botão Salvar e não nas trocas por Ajax.
- **Mandante:** horário, local e taxa do cadastro num resumo só leitura (`registro-jogo-resumo`, um `dl` em uma coluna no celular e três a partir de 768px), com link para Meus Dados. **Visitante:** início, fim, campo, endereço e taxa opcionais; as atualizações por Ajax nunca redesenham esses campos, para não perder o que foi digitado.
- **Mensagens:** `p:growl` da página, só com o resumo (as mensagens de campo obrigatório têm resumo igual ao detalhe). Depois de "Salvar na agenda", `registroJogoMostrarErro()` traz o primeiro campo com erro para a tela, sem focar. Uma falha ao abrir o formulário aparece num `am-alert` com "Tentar novamente".
- **Ações:** "Salvar na agenda" fica acima de "Cancelar" no celular (`column-reverse`) e à direita a partir de 576px.
- **Agenda:** "Registrar jogo" na barra do topo e no dia vazio ("Registrar jogo neste dia"). Os dois usam `ajax="false"` e `immediate`, para navegar sem validar os campos de placar da página, e levam o dia selecionado. O cartão do jogo registrado usa a estrutura dos jogos (`agenda-evento`, `agenda-confronto`, `agenda-dados`). A cor vem da situação (Agendado → `--jogo`, Aguardando placar → `--placar-pendente`, Realizado → `--placar-confirmado`). Tem o selo "Registrado por você" (`agenda-evento-origem`) e "Gerar flyer" para jogo futuro. O `p:messages` da carga mostra só avisos e erros: o "Jogo registrado" (flash) já vai para o growl global.
- **Placar e cancelamento (ARENA-71):** no cartão do jogo registrado, o placar usa os blocos da agenda (`agenda-placar--pendente` para informar ou corrigir, `agenda-placar--final` com "Corrigir placar") e o cancelamento usa `agenda-cancelamento`, com "Voltar" e "Cancelar jogo". Só uma das duas ações fica aberta por vez. O jogo cancelado recebe `agenda-evento--cancelado`, fica sem botões e marca o dia em vermelho.
- **Busca:** o atalho `busca-registro` fica dentro de `dataView`, acima dos resultados, e por isso acompanha cada busca. Sem adversários, ganha destaque (borda ciano e botão cheio); com resultados, fica discreto (botão contornado). Envia só data, modalidade e categoria (`process`).


## 5.12 Gestão de Time (ARENA-105)

`gestao-time`, `partidas-gestao`, `estatisticas-gestao` e `estatisticas-jogador` (`css/gestao-time.css`, prefixo `gt-`; `js/gestao-time.js`). Vieram da branch `ARENA-42`, desktop first, e foram refeitas neste padrão.

- **Cabeçalho comum:** `WEB-INF/template/gestao-cabecalho.xhtml` com as abas Jogadores, Partidas e Estatísticas (3 colunas mesmo em 320px; ícones a partir de 576px) e o bloqueio para quem não tem acesso completo.
- **Elenco:** cartões (1 coluna; 2 a partir de 768px; 3 a partir de 1200px). Incluir e editar pelo diálogo; ativar/inativar com confirmação.
- **Prancheta:** o campo ocupa a largura toda no celular; as posições têm `left/top` inline (coordenadas da formação, exceção do item 7.4). No celular, Disponíveis e Reservas ficam em abas e o jogador selecionado ganha uma barra fixa acima da barra inferior (`gt-selecao`). Essa barra fica **fora** do `am-card`, porque o `backdrop-filter` do card faz o `position: fixed` se prender a ele. A partir de 768px as duas listas aparecem juntas; a partir de 1200px, campo e listas ficam lado a lado.
- **Súmula:** campos de camisa/posição na primeira linha e gols/cartões na segunda no celular; 5 colunas a partir de 768px. Os campos enviam o valor por Ajax ao mudar (`global="false"`), para não perder o que foi digitado quando a prancheta é redesenhada.
## 6. Tabelas

1. **Padrão: cartões ou reflow** quando cada linha é lida sozinha (agenda, notificações, convites).
2. **Rolagem em contêiner próprio** quando é preciso comparar colunas (ranking, admin): envolver em
   `<div class="am-table-scroll" tabindex="0" role="region" aria-label="...">`. A página não rola na horizontal; o contêiner mostra sombras nas bordas enquanto há colunas escondidas. A largura mínima da tabela é ajustável por `style="--am-table-min-width: 640px"` ou classe da página.

## 7. Extração de estilos por página

Ao migrar uma tela (ARENA-89 a 98):

1. Mover o bloco `<style>` e os `style="..."` da página para `css/<modulo>.css` com prefixo do módulo (ex.: `css/agenda.css` com `agenda-*`), carregado por `h:outputStylesheet` depois de `styles.css`.
2. Reescrever as regras como mobile first (base para celular, `min-width` para ampliar); trocar cores e espaços fixos por tokens.
3. Reaproveitar `am-*` antes de criar classe nova. Se um padrão aparecer em duas telas, ele sobe para `styles.css`.
4. Manter `style` inline só para valores dinâmicos vindos do EL (ex.: cor do time).
5. Conferir estados de carregamento, vazio, erro e sucesso, e as atualizações Ajax (`update`) que dependem de ids.

## 8. Checklist de validação por entrega

- [ ] Sem rolagem horizontal da página em 320, 360, 390/430, 768, 1024 e 1440px e em um celular na horizontal.
- [ ] Botões, links de ação e campos com área de toque ≥ 44px no celular.
- [ ] Tab percorre a tela em ordem lógica, com foco visível; diálogos podem ser fechados pelo teclado.
- [ ] Zoom do navegador em 200% e texto ampliado sem perder conteúdo ou ações.
- [ ] Nomes longos (time, liga, campo, endereço) quebram ou têm acesso ao texto completo.
- [ ] Estados desabilitado, erro e sucesso visíveis sem depender só de cor.
- [ ] Mensagens Ajax (growl/messages) aparecem e não cobrem a ação focada.
- [ ] Antes/depois registrado no Jira da história.

### Lições da homologação (ARENA-99) para telas novas

- [ ] **Testar na aplicação real**, com banco e backend. Uma prévia estática não pega `update`/`process` quebrado nem regra do servidor.
- [ ] Dentro de `ui:repeat`, `p:dataView`, `p:dataTable` (NamingContainers), `update`/`process` relativos só enxergam a própria linha. Para painéis de fora, use ids absolutos (`:form:...`) ou `@form`. Um id não encontrado quebra a renderização da página inteira.
- [ ] Foco depois de fechar um `p:dialog`: o PrimeFaces devolve o foco ao elemento anterior 100 ms após o `hide()`. Mova o foco depois disso (ex.: `setTimeout` de 150 ms). No `p:selectOneMenu`, o elemento focável é `<id>_label`.
- [ ] Depois de uma ação AJAX, a tela continua no mesmo contexto (dia, aba, item selecionado), sem voltar ao início.
- [ ] Mensagem de erro do backend chega ao usuário sem prefixo HTTP (`getResponseBodyAsString()`).
- [ ] Filtros com valor padrão (modalidade, período) partem do que o time usa.
- [ ] Nada de e-mail real em homologação: aponte `spring.mail.*` para um SMTP local.
