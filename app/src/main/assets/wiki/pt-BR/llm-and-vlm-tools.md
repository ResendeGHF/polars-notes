# Chat LLM e ferramentas VLM do Math Studio

O Polars inclui uma camada de IA opcional: um assistente de chat flutuante, LLM para Resumo, manuscrito para LaTeX/Markdown, Ajuste com IA em Digitalizar traço, nomeação por IA e uma ponte segura de ferramentas que permite ao modelo selecionado operar o Math Studio e o Python Notebook. Recursos de IA são invocados pelo usuário: o Polars contata um provedor somente quando você usa um deles. Perfis de provedor, chaves e fluxos de dados são abordados aqui; detalhes de modelos de OCR/manuscrito estão em [Estudo, OCR, manuscrito e IA](study-ai.md).

## Perfis de provedor e papéis

- Configure perfis nomeados em **Configurações → OCR → Modelos de IA**. Provedores com suporte: **Gemini**, **Compatível com OpenAI**, **Claude (Anthropic)** e endpoints **Personalizado** compatíveis com OpenAI (Ollama, LM Studio, llama.cpp, auto-hospedados).
- Cada perfil armazena provedor, nome do modelo, URL base opcional e chave de API. Chaves ficam separadas em SharedPreferences privadas (`latex_ai.xml`), nunca em backups de configurações ou exportações JSON de perfis.
- Dois padrões de papel: **Padrão leve** (resumos de chat, extração de texto de imagem de página, nomeação de chat por IA, LLM para Resumo, trabalho leve em segundo plano) e **Padrão de raciocínio** (conversão manuscrito para LaTeX/Markdown e padrão do chatbot). **Modelo para tarefas de fundo** decide qual papel os trabalhos em segundo plano preferem, com fallback para o outro papel configurado.
- IDs de modelo padrão embutidos são modelos atuais GA/amigáveis à camada gratuita (Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`); IDs salvos aposentados/com cota pesada migram ao carregar, enquanto IDs de modelo personalizados permanecem inalterados.
- **Formatos de requisição:** Gemini usa o cabeçalho `x-goog-api-key` e o formato generateContent do Gemini; OpenAI usa `/v1/chat/completions`, `max_completion_tokens`, opções atuais de esforço de raciocínio e pensamento baixo/desativado quando configurado; Anthropic usa `/v1/messages` com endpoints normalizados por versão e preserva blocos de raciocínio entre rodadas de ferramentas; endpoints personalizados usam o formato chat-completions compatível com OpenAI. Respostas vazias/truncadas por comprimento exibem um erro legível. Uma imagem por requisição é usada para tarefas leves de visão, com imagens limitadas pelas preferências de borda máxima/detalhe.

## Painel de chat flutuante

- Abra pelo botão **Chat de IA** da barra de ferramentas. É um painel flutuante arrastável e redimensionável sobre o editor (28%–100% de largura; 35%–100% de altura; geometria persistida). Arraste o cabeçalho/bordas/cantos; alças de redimensionamento são visíveis e utilizáveis.
- **Lista de chats por documento:** cada nota ou tela tem sua própria lista de chats para a sessão do app. Inicie um novo chat, abra um existente, renomeie, **Nomear com IA** ou exclua após confirmação. Chats ficam em memória durante a sessão e não são gravados no arquivo da nota nem enviados ao Polars.
- **Vários chats nomeados:** mensagens, rascunho, seleção de página e resumo contínuo pertencem a cada chat. Respostas e nomeação por IA continuam em segundo plano enquanto você troca de abas; o botão fechar apenas oculta o painel.
- **Nomeação automática:** um novo chat recebe um nome inicial baseado na nota e pode ser refinado a partir do primeiro prompt; **Nomear com IA** pede ao modelo de fundo (ou selecionado) um título curto a partir de contexto limitado da conversa.
- **As respostas usam o idioma do seu último prompt**, mesmo quando notas/anexos estão em outro idioma. A formatação da resposta suporta Markdown, matemática LaTeX e código cercado.
- **Anexos de página:** o campo Páginas aceita especificações como `1-3`, `1,3,5`, página atual como padrão ou vazio. Até 10.000 páginas podem ser selecionadas; mais de cinco páginas são combinadas num único PDF em vez de imagens individuais. Em telas não há páginas, então seleção/ferramentas de nota/contexto são usados.

### Pipeline de contexto para economizar tokens

Todas as opções estão em Configurações → OCR (otimizações de LLM):

- **RAG local:** notas são divididas em blocos por títulos/parágrafos e embutidas como vetores determinísticos normalizados de bag-of-words com hash de 64 dimensões em SQLite privado do app (`llm_rag.db`). A recuperação combina similaridade de cosseno e sobreposição de tokens e envia apenas os top-K blocos (tamanho do bloco 200–4000, top-K 1–10; embutir ao salvar opcional). Notas em cofre criptografado são excluídas da indexação.
- **Ferramentas de nota preguiçosas:** em vez de pré-carregar notas inteiras, envie títulos/metadados e exponha uma ferramenta `read_note`; o modelo a chama apenas quando necessário. `read_note` retorna texto simples limitado (formatação aparada se habilitado).
- **Seleção ativa:** durante a edição, envie apenas o parágrafo/destaque/texto selecionado em vez da nota inteira (quando habilitado).
- **Janela de histórico e resumo contínuo:** mantenha as últimas N mensagens literalmente (2–20, padrão 6); turnos mais antigos se dobram num resumo contínuo compacto via modelo de fundo com fallback local.
- **Economia de imagens:** extraia cada imagem de página/foto uma vez para texto/descrição visual em cache com o modelo de visão de fundo e reutilize depois; remova cargas de imagem de turnos antigos do histórico; limite a borda máxima da imagem (256–2048 px, padrão 1024); miniaturas de imagem de baixo detalhe opcionais.
- **Cache de prompt:** instruções estáticas do sistema permanecem primeiro e idênticas para que provedores que armazenam prefixos possam reutilizá-las (incluindo pontos de cache da Anthropic).
- **Limites de formatação e saída:** apare o excesso de HTML/Markdown antes de adicionar texto da nota, limite tokens de saída gerados (128–8192, padrão 4096) e configure frações de largura/altura do painel.

### Renderização rica de respostas

Mensagens de chat são divididas em **texto corrido** e **blocos de código cercados**:

- **Texto corrido:** renderizado num Android WebView sem scripts e com arquivo/conteúdo/rede desativados, cuja altura é medida em pixels CSS e consultada novamente após carregamento/atualizações de HTML/mudanças de largura. Isso evita que respostas colapsem em uma linha ou ocultem texto até redimensionar. A navegação é bloqueada.
- **Equações:** LaTeX `$...$`, `$$...$$`, `\(...\)` e `\[...\]` são suportados. Fórmulas são compostas em bitmaps/HTML dimensionados pela densidade de exibição atual para que seu tamanho CSS corresponda ao texto do corpo em vez de inflar ou encolher; equações de exibição largas escalam proporcionalmente para caber na largura do balão.
- **Blocos de código:** cada bloco cercado mostra um indicador de linguagem, código monoespaçado com cores de sintaxe, botão de copiar, rolagem horizontal para linhas longas e rolagem vertical interna limitada a 360 dp para que código muito longo não cubra o resto da resposta. Cercas com til e cercas não fechadas são suportadas.
- **Status/erros:** indicador de ocupado, cartão de erro legível, ações copiar prompt/resposta, fallback de resposta vazia.

## Ponte segura de ferramentas VLM

### Corretor de políticas (`VlmPolicyBroker`)

- Toda ferramenta em `MathStudioCatalog` recebe uma política por ferramenta em **Configurações → Políticas VLM** (sua própria categoria em Configurações, agrupada por painel). Escolhas: **Permitir** (executar sem perguntar), **Perguntar** (padrão; mostrar confirmação exata), **Negar** (bloquear).
- O padrão quando não há valor salvo é **Perguntar**. Políticas são armazenadas nas preferências comuns do app (`Preferences.vlmToolPolicies`, em `config/`), sem chaves secretas; são incluídas em backups de configurações e na lista de backup Android de `config/`.
- **Fluxo Perguntar:** `authorize()`/`request()` constrói um `VlmApprovalRequest` contendo painel, nome da ferramenta, título, descrição, resumo limitado dos argumentos JSON (excluindo `code`; até 4.000 caracteres) e — quando presente — o argumento `code` bruto (até 20.000 caracteres) com linguagem `python`/`markdown`/`text`. As requisições são enfileiradas e bloqueiam a thread de ferramentas do modelo até o usuário pressionar explicitamente Permitir ou Negar; não há tempo limite nem fechamento por ciclo de vida/fora. O modelo recebe `{ "ok": false, "denied": true, ... }` na negação.
- **Diálogo de aprovação:** montado na raiz da activity, então aparece na tela mesmo quando o painel flutuante do chat está oculto ou outra aba está trabalhando em segundo plano. Painel responsivo largo (até 860 dp, `DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)`), chip do painel, id da ferramenta, descrição, cartão de argumentos e código Python num `ChatCodeBlock` separado, com realce de sintaxe, selecionável e copiável. Somente os botões explícitos Negar ou Permitir podem responder; toques fora, Voltar e mudanças de visibilidade do painel não fazem nada.
- **Tratamento de resultados:** ferramentas negadas/desconhecidas nunca executam; falhas retornam um resultado de ferramenta JSON `{ok:false,error:...}` ao modelo. Resultados de ferramentas são truncados em ~14.000 caracteres para a viagem de volta ao provedor.

### Persistência e roteamento de instâncias

- **Comportamento padrão:** a primeira ação do Math Studio numa requisição de chat cria uma **nova instância do Math Studio** com um nome descritivo específico da tarefa (a partir de `instance_name`/`instance_title` do modelo ou um fallback derivado da ferramenta, como `Calculation: 2 + 3 * 4`, `2D Graph: sin(x)`, `Python Plot`) e coloca seu botão de 48 px na página/tela ativa perto do centro da visualização, evitando sobreposição com botões existentes. A cor do botão cicla pela paleta de seis cores ou segue `color` opcional (blue/green/red/yellow/purple/orange ou 0–5).
- Todas as mudanças de estado dessa requisição rodam contra o espaço de trabalho restaurado da instância, são capturadas via `MathStudioData.capture` e armazenadas no `studioJson` do item de instância (além do salvamento automático da nota/tela). Python usa a mesma chave de sessão/namespace/sandbox por instância que uma instância aberta pelo usuário.
- **Chamadas relacionadas reutilizam a instância atual:** a primeira ferramenta matemática mutante cria/usa uma, e chamadas posteriores no mesmo turno do assistente sem alvo explícito vão para essa mesma instância. Um `math_studio_create_instance` explícito sempre cria outra instância nomeada.
- **Direcionamento:** toda ferramenta de ação aceita `instance_id` opcional (id do espaço de trabalho retornado por create/list) e `instance_name` (nome existente, ou novo nome descritivo ao criar sob demanda). `instance_id="note"` (aliases `main`, `studio`, regular/default) aponta para o espaço de trabalho principal do Math Studio da nota. Um alvo nomeado que não existe falha com um erro útil (exceto `instance_name` numa ferramenta que cria automaticamente, que nomeia a nova instância).
- **Ao vivo vs snapshot:** se o Math Studio (principal ou instância correspondente) estiver aberto para o alvo, a ferramenta roda no estado Compose ao vivo e persiste pelo seu callback normal; caso contrário, restaura o snapshot salvo em objetos de estado temporários, executa, captura, grava de volta e agenda o salvamento automático.
- **Listar instâncias:** `math_studio_list_instances` retorna `{instance_id, name, tab}` para cada botão do Math Studio na nota/tela ativa (somente leitura, nenhum espaço de trabalho criado).
- **Enriquecimento do resultado da ferramenta:** resultados direcionados a instâncias incluem `instance_id`, `instance_name` e `instance_created: true` quando recém-criada, para que o assistente possa dizer o nome ao usuário e continuar direcionando a ela.
- O trabalho é salvo como se o usuário o tivesse feito: histórico/variáveis da calculadora, entradas/resultados do solver, configurações de gráfico/campo/dados, entradas/resultados de matriz, células/saídas/variáveis/arquivos de sandbox do Python e aba selecionada vivem todos no snapshot; gráficos/fórmulas/tabelas/imagens inseridos são itens reais da nota/tela.

### Catálogo completo de ferramentas (39 ferramentas)

Todas as ferramentas de ação aceitam `instance_id`/`instance_name` opcionais. `math_studio_create_instance`, `math_studio_list_instances` e `math_catalog_search` não são direcionáveis a instâncias.

#### Calculadora (painel: Calculadora)
- `math_calculator_evaluate` — avalia expressão (simples ou LaTeX) na Calculadora, ângulo opcional (`radians`/`degrees`); retorna resultado/erro/ângulo.
- `math_calculator_clear` — limpa entrada/resultado/erro.
- `math_calculator_insert_result` — insere o resultado atual da calculadora na nota/tela ativa como fórmula.

#### Solver (painel: Solver)
- `math_solver_solve` — configura/executa entrada com ops `evaluate`, `simplify`, `derivative`, `integral`, `definite`, `deriv_at`, `limit`, `taylor`, `solve`, `ode`, `montecarlo`; campos incluem variable, at/from/to/order/y0/ode_method/method/samples/seed; retorna result, detail, LaTeX, error.
- `math_solver_insert_result` — insere resultado/fórmula do solver na nota/tela.

#### Gráfico 2D (painel: Gráfico 2D)
- `math_graph2d_configure` — modo `CARTESIAN`/`POLAR`/`PARAMETRIC`/`IMPLICIT`/`COMPLEX`, expressions/param_x/param_y/implicit/complex, voltas polares, limites x/y, grade, reset_view.
- `math_graph2d_insert` — configuração opcional e depois exporta o PNG da visualização atual e insere na nota/tela.

#### Gráfico 3D (painel: Gráfico 3D)
- `math_graph3d_configure` — modo `CARTESIAN`/`CYLINDRICAL`/`SPHERICAL`/`PARAMETRIC`/`IMPLICIT`/`COMPLEX`, expressions/arrays param/complex, component, limites, grade, lock_domain, resolution.
- `math_graph3d_insert` — configuração opcional e depois exporta a imagem da superfície 3D e insere.

#### Campos (painel: Campos)
- `math_fields_configure` — listas escalar/vetor 2D/3D, intervalos, centro, densidade, nível, paleta, grade, color_by_value.
- `math_fields_insert` — exporta o PNG da visualização atual do campo e insere.

#### Cálculo (painel: Cálculo)
- `math_calculus_compute` — ferramenta uma de `derivative`, `integral`, `ode`, `root`, `limit`, `series` com campos expression/variable/at/order/a/b/method/ODE/root/series.
- `math_calculus_insert_result` — insere o resultado atual de cálculo como fórmula.

#### Simbólico (painel: Simbólico)
- `math_symbolic_compute` — operação `derivative`, `second_derivative`, `integral`, `simplify`, `expand`, `taylor`, `solve`, `limit`; expressão, variável, at, ordem.
- `math_symbolic_insert_result` — insere o resultado simbólico na nota/tela.

#### Unidades (painel: Unidades)
- `math_units_convert` — valor/de/para (+ categoria opcional), retorna o numérico convertido e a lista de equivalentes.

#### Laboratório de dados (painel: Laboratório de dados)
- `math_data_import_csv` — texto CSV/separado por espaço/tabulação, modo `PAIRS`/`XYERR`/`TABLE`, nome opcional de série/tabela.
- `math_data_configure` — título, rótulos, intervalos, escalas (`LINEAR`/`LOG10`/`POWER`), paleta (`STUDIO`/`TABLEAU`/`PASTEL`/`NEON`), grade, show_tangents.
- `math_data_insert` — exporta o PNG do gráfico atual do Laboratório de dados e insere.

#### Matriz (painel: Matriz)
- `math_matrix_add` — adiciona matriz nomeada a partir de células em linhas ou texto CSV.
- `math_matrix_set_cells` — substitui/define células de matriz existente pelo nome.
- `math_matrix_evaluate` — avalia expressão de matriz (`A*B`, `det(A)`, `inv(A)`, etc.), frações opcional.
- `math_matrix_remove` — remove matriz nomeada.
- `math_matrix_insert_result` — expressão/frações/parte opcionais; coloca o resultado atual como tabela(s)/número(s) nativos ou uma parte rotulada de pacote.

#### Python (painel: Python)
- `math_python_start_engine` — inicia o motor Python compartilhado e registra a sessão desta nota/instância.
- `math_python_stop_engine` — para o motor compartilhado para todas as sessões.
- `math_python_shutdown_notebook` — encerra esta sessão/kernel alvo (mantém células/arquivos).
- `math_python_add_cell` — adiciona célula de código ou markdown, retorna cell_id/index/kind.
- `math_python_set_cell_code` — define o código-fonte da célula por id ou última célula.
- `math_python_run_cell` — adiciona/atualiza e executa célula Python; `place_image=true` coloca saídas de imagem, `place_tables=true` coloca saídas de tabela na nota/tela ativa; espera até 180 s e retorna prévias de stdout/stderr/erro/saída e contagens colocadas.
- `math_python_run_all` — executa todas as células de código em ordem com flags de colocação opcionais.
- `math_python_restart` — reinicia o kernel alvo (limpa namespace, mantém arquivos/células).
- `math_python_interrupt` — cancela células Python na fila/em execução desta nota/instância.
- `math_python_clear_outputs` — limpa saídas em cache de todas as células.
- `math_python_read_notebook` — retorna células (code/kind/exec/busy) e resumos de saída.

#### Catálogo e Math Studio (painéis: Catálogo / Math Studio)
- `math_catalog_search` — pesquisa catálogo de funções/constantes; retorna nomes/sintaxe/descrições.
- `math_studio_create_instance` — cria um novo botão de instância nomeada do Math Studio (nome obrigatório; cor e aba opcionais); retorna `instance_id`, `instance_name`, `placed`, `tab` opcional.
- `math_studio_list_instances` — lista botões de instância com ids/nomes/abas salvas.
- `math_studio_open_tab` — muda o Math Studio alvo para `CALCULATOR`, `SOLVER`, `GRAPH_2D`, `GRAPH_3D`, `FIELDS`, `CALCULUS`, `DATA`, `MATRIX`, `PYTHON`, `SYMBOLIC`, `UNITS` ou `CATALOG`.

### Exemplos de prompts e fluxos de trabalho

- **Gráfico nomeado numa nova instância:** “Crie uma instância do Math Studio chamada Sine Wave Plot e faça o gráfico de `sin(x)` de -2π a 2π, depois adicione o gráfico à página.” O modelo chama `math_studio_create_instance` (nome/aba opcional), `math_graph2d_configure`/`math_graph2d_insert` com o `instance_id` retornado e relata o resultado real. O botão aparece na nota/tela e, ao tocá-lo, o gráfico configurado reabre.
- **Resultado de matriz:** “Calcule `det([[2,1],[1,3]])` e determinantes/inversa numa nova instância, depois coloque o resultado na tela como tabela/número.” Usa `math_matrix_add`, `math_matrix_evaluate`, `math_matrix_insert_result`.
- **Gráfico Python:** “Use Python para traçar uma onda senoidal amortecida e coloque a imagem na tela numa nova instância chamada Damped Oscillation.” O modelo pode criar a instância e depois `math_python_run_cell(code=..., place_image=true)`; espera pelo ambiente, salva a célula/saída na instância e insere a imagem.
- **Continuar trabalho existente:** “Execute outra célula na instância chamada Damped Oscillation” → o modelo chama `math_studio_list_instances`, encontra o id/nome e depois passa `instance_id`/`instance_name` para `math_python_run_cell`. Como os IDs de espaço de trabalho são UUIDs no processo, liste novamente após reiniciar o app; os nomes permanecem estáveis.
- **Espaço principal explicitamente:** “Use o Math Studio principal da nota para resolver `x^2 - 4 = 0`” → `instance_id="note"`.

## Outros recursos de IA

- **LLM para Resumo:** usa o Padrão leve para amostrar até quatro páginas representativas (as duas primeiras páginas de abertura para detalhes de capa/título/curso/instrutor, uma do meio, a última) com borda limitada de 768 px numa única requisição; extrai nomes visíveis de professor/instrutor/autor e os principais tópicos tanto para o resumo quanto para palavras-chave, escreve no idioma da interface do app, abre o editor de metadados compartilhado para revisão antes de salvar.
- **Converter manuscrito para LaTeX/Markdown:** renderiza a nota paginada inteira num PDF temporário, rasteriza páginas (borda longa ≤1600 px), pede ao modelo de visão Padrão de raciocínio corpo LaTeX simples ou Markdown com títulos/listas/tabelas com `$...$`/`\[...\]`; remove cercas de código/preâmbulos, sanitiza LaTeX, grava via seletor de criar documento com progresso/cancelamento. Somente notas paginadas.
- **Ajuste com IA em Digitalizar traço:** pede ao modelo de visão de fundo parâmetros de traço por página, normaliza para uma receita explícita de limite manual/sem realce automático, exibe a foto ao lado da prévia de bordas.
- **Nomear com IA / resumos de chat / extração de imagens:** usam o papel Leve/fundo com fallback local.

## Privacidade, segurança e limitações

- Apenas prompts, contexto/anexos limitados, chave de API e (quando ferramentas executam) argumentos/resultados de ferramentas são enviados ao provedor selecionado; não existe relay/servidor Polars. Políticas do provedor regem a retenção. Um endpoint `http://` personalizado não é criptografado.
- Argumentos/código propostos pelo modelo não são confiáveis. Mantenha ferramentas Python/de escrita em notas em **Perguntar** ou **Negar** se não quiser edições autônomas; revise o bloco Python do diálogo de aprovação. Código aprovado executa localmente sob os limites de sandbox do app + guarda de caminhos do runtime Python, que não são uma prisão do SO. Pedidos de aprovação de chats em segundo plano sempre aparecem no diálogo obrigatório do app e não podem ser fechados por acidente.
- Ferramentas negadas retornam JSON de recusa ao modelo; um modelo pode tentar outra ferramenta, então políticas negar/permitir são a fronteira de segurança, não a redação do prompt.
- Chats ficam em memória pela sessão do app; chats/mensagens nomeados não são persistidos em disco. Índice/caches de RAG são privados do app e excluídos do backup; notas em cofre criptografado são excluídas dos índices de RAG/links.
- Alguns endpoints mais antigos/personalizados rejeitam esquemas de ferramentas. O cliente trata erros de ferramenta não suportada tentando novamente sem ferramentas quando apropriado, então o fluxo de resposta ainda funciona, mas ações do Math Studio ficam indisponíveis nesse endpoint.
- Se nenhum modelo estiver configurado, o chat mostra uma mensagem de configuração; adicione um perfil em Configurações → OCR → Modelos de IA. Erros/falhas de esquema de ferramenta são reportados como resultados reais de ferramenta, nunca ações fabricadas.

## Solução de problemas

- **Todas as ferramentas mostram “Perguntar” toda vez:** esse é o padrão; altere a política por ferramenta em Configurações → Políticas VLM. Redefinir esta página restaura os padrões.
- **“Denied by the user's secure VLM policy”:** a política é Negar ou você pressionou Negar no diálogo Perguntar. O diálogo Perguntar não pode ser fechado tocando fora nem com Voltar; somente Permitir/Negar o responde. Pergunte de novo e Permitir, ou ajuste a política.
- **Instância não encontrada após reiniciar o app:** ids de espaço de trabalho são efêmeros por processo; chame `math_studio_list_instances` e passe o id atual ou use o `instance_name` exato.
- **Ferramenta Python expira:** `math_python_run_cell` espera até 180 s; verifique o estado do Gerenciador de Computação/motor, importações ausentes, loops infinitos ou aumente a atenção da política. Use `math_python_interrupt` ou pare o motor; inspecione stdout/stderr/erro no resultado da ferramenta.
- **Ferramenta não colocou a saída:** verifique `inserted`/`placed_images`/`placed_tables` e campos de erro; o snapshot/configuração da instância ainda é salvo mesmo se a colocação na nota falhar (por exemplo, sem página/alvo ativo ou falha ao montar imagem). Tente inserir novamente com a mesma instância.
- **Resposta colapsa em uma linha/sem texto:** corrigido pela medição de altura do WebView em pixels CSS e polling pós-carregamento/redimensionamento; se um build antigo ainda mostrar isso, atualizar é recomendado.
- **Bloco de código cobre a resposta:** blocos de código são limitados a 360 dp de altura com rolagem vertical interna e rolagem horizontal para linhas longas; atualize para a versão atual.

## Páginas relacionadas

- [Estudo, OCR, manuscrito e IA](study-ai.md) — reconhecimento de OCR/fórmulas, conversão LaTeX/Markdown, Ajuste com IA em Digitalizar traço.
- [Math Studio e Calculadora](math-studio.md) — todos os painéis matemáticos e a sintaxe de expressões que as ferramentas controlam.
- [Python Notebook](python-notebook.md) — runtime, sandbox, pacotes, saídas.
- [Referência de Configurações](preferences.md) — cada ajuste de LLM e política VLM.
