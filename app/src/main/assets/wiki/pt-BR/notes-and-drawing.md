# Notas, desenho e páginas

## Dois tipos de documento

- **Notas (`.pnote`)** têm páginas de tamanho fixo, com um tamanho de papel e orientação. Use-as para anotações de aula, exercícios, anotações com base em PDF e páginas que você pode imprimir ou exportar.
- **Telas (`.pcanva`)** são uma única superfície sem fim. Use-as para mapas mentais, diagramas grandes e brainstormings que crescem em qualquer direção.

Ambos usam a mesma tinta, edição, seleção, formas, mecanismo de fluxo de texto, Math Studio, links e estilo de tabela. Uma nota gerencia páginas; uma tela tem uma única visão ilimitada com pontos de referência opcionais e um minimapa. Internamente, as páginas usam coordenadas de pixel do espaço de criação a 150 DPI: uma fonte de 13 pt é renderizada em `13 × 150 / 72` pixels de página, para que as exportações preservem o tamanho físico. Itens de tela infinita ficam em coordenadas de conteúdo e são transformados por zoom/pan.

## Início rápido

1. Escolha uma **pasta de notas** na configuração ou use o local **Armazenamento interno** do aplicativo. As notas são salvas automaticamente.
2. Crie uma **nota** ou uma **tela** a partir de Início. Mantenha documentos abertos em **abas**, opcionalmente com visualização dividida.
3. Escreva com uma stylus ou ative **Desenhar com o dedo** em Configurações → Toque e teclas. Faça pinça para zoom e arraste para mover.
4. Abra **Configurações → Barra de ferramentas → Configurar barras de ferramentas** para escolher quais ferramentas aparecem e onde a barra fica.
5. Use o menu **Inserir** para imagens, câmera, Digitalizar páginas, páginas de imagem, adesivos, áudio, links de nota, modelos, notas adesivas e instâncias do Math Studio. Links clicáveis (sites ou locais na nota) ficam em textos e itens selecionados.

## Espaço de trabalho, abas e interface

- **Abas persistentes:** abra vários arquivos ao mesmo tempo; cada aba mantém sua própria viewport, estado de seleção e pilha de voltar. Defina **Abrir arquivos em abas** em Configurações → Notas, escolha um orçamento de memória de abas (descarregar/reabrir por LRU) e arraste uma aba para uma metade para dividir, além de usar `Ctrl+Shift+T` para reabrir a última aba fechada.
- **Visualização dividida:** dois painéis independentes lado a lado. As barras de ferramentas podem ser compartilhadas ou independentes; uma barra dividida compartilhada usa um único layout para ambos os painéis.
- **Bandeja e barra superior:** a faixa acima dos painéis contém Início/voltar, Painel lateral, abas abertas e ferramentas configuráveis à direita, como Configurações, Cast, Temporizadores (Pomodoro/cronômetro) e Hora com bateria. Pressione e segure uma barra de ferramentas/borda para realocá-la; ancoragem/flutuação e tamanho ficam em Configurações → Barra de ferramentas.
- **Painel lateral:** miniaturas de páginas, sumário/marcadores, resultados de busca e lista de anotações. Pode ser ancorado ou aberto como painel flutuante; Configurações → Início e arquivos controla as seções da barra lateral.
- **Barras de ferramentas flutuantes ou ancoradas:** superior, inferior, esquerda ou direita; Compacta/Regular/Confortável; pré-visualização ao vivo em Configurações → Barra de ferramentas; estúdio pesquisável de arrastar e soltar com espaços de trabalho salvos, modelos, faixas por seção e controles de formas ocultas/conectores.
- **Estojo e barra de zoom:** o estojo flutuante opcional guarda predefinições salvas de caneta/marca-texto/forma, com renomear/reordenar/remover/editar e anotações de largura (ponto ou número). A barra de zoom opcional mostra o zoom atual e o estado de bloqueio.
- **Vidro líquido:** desfoque/refração experimentais do Android 12+ atrás da interface flutuante, menus na janela, painéis laterais e barras de ferramentas; Android 13+ usa o shader AGSL e controle deslizante de intensidade. Início/tela permanecem sólidos. A página por baixo é capturada como pano de fundo; o conteúdo nunca é gravado em outro lugar.
- **Início e navegação:** Início é o navegador de arquivos; a barra lateral alterna entre Recentes, Modelos, Fixados, Cores, Arquivos, Sincronização, Lixeira e Sobre. Consulte [Início, arquivos, importações e exportações](home-and-files.md).

## Ferramentas de escrita em detalhe

### Família de canetas

- **Caneta:** tinta à mão livre sensível à pressão, com espessura, opacidade, sensibilidade à pressão, suavização/estabilização (força e cruzamento), rastro, brilho/neon e faixa de largura ajustáveis.
- **Caligrafia:** modelo de pincel de ponta larga que engrossa com pressão/direção e começa traços descendentes grossos ao refazer um traço fino.
- **Caneta de velocidade:** largura dinâmica guiada pela velocidade da ponta; configure Afinamento, Suavização e Velocidade máxima. A largura é continuada através das bordas da página e mantida ao levantar a caneta.
- **Caneta afunilada:** afunila as extremidades do traço com largura de ponta configurável.
- **Caneta tracejada:** configure comprimento do traço e espaço.
- **Lápis:** traço com textura/estilo grafite.
- **Marca-texto:** marcador largo translúcido com ponta Redonda ou Quadrada, Intensidade/translucidez, **Manter em segundo plano** opcional (fica abaixo da tinta posterior), modo pautado **Linha reta**, **Inverso** para escurecer/clarear, **Ajustar a formas**, bloqueio de escala e **Expandir intervalo** (4–120 ativado, 4–40 desativado).
- **Opções compartilhadas:** **Círculo para selecionar** transforma um laço fechado da caneta em uma seleção em vez de tinta; **Expandir intervalo** estende as larguras das canetas até 100 seguindo os pontos curvos de largura; as larguras encaixam em pixels inteiros/meios pixels; **Escala** mantém a espessura na tela constante durante o zoom.
- **Estabilização:** um filtro adaptativo 1-euro suaviza tremores; Força e Cruzamento ajustam quanto e em que velocidade de desenho ele se aplica. Cada ferramenta lembra suas próprias configurações; o HUD de depuração pode mostrar telemetria de estabilização.
- **Renderização de baixa latência:** dispositivos padrão usam tinta úmida prevista/bufferizada na frente; hardware Onyx BOOX compatível usa o SDK Onyx fornecido internamente e a forma de onda e-ink A2. A tinta úmida é confirmada em traços vetoriais; o arquivo final armazena amostras, configuração da ferramenta e pressão, nunca um bitmap achatado.

### Camadas de tinta

- **Gerenciador de camadas:** adicione o item **Camadas** à barra de ferramentas (fica no grupo **Estilos** por padrão; configure em **Configurar barras de ferramentas**). Em notas paginadas ele abre a aba **Camadas** do painel lateral; em telas infinitas abre uma planilha temática. As camadas valem para o documento inteiro, então a mesma pilha e camada ativa se aplicam a todas as páginas da nota ou a toda a tela.
- **Operações:** **Adicionar camada** cria uma camada acima da ativa e a ativa. Toque em uma camada para ativá-la; use o botão de olho para mostrar/ocultar e o de cadeado para bloquear/desbloquear. O menu de três pontos oferece renomear, mover para cima/baixo, duplicar, mesclar com outra camada (apenas camadas com mesma visibilidade e desbloqueadas), mover a seleção atual para cá e excluir (com confirmação). Toda alteração de camada e movimento de seleção pode ser desfeito/refeito; trocar a camada ativa é imediato.
- **Desenho e edição:** nova tinta, formas, texto, imagens, notas adesivas, tabelas, resultados do Math Studio e conteúdo colado/importado entram na camada ativa (se ela estiver oculta ou bloqueada, na camada visível e desbloqueada mais alta). Camadas ocultas são ignoradas na renderização, seleção/teste de toque, borrachas, toques em texto/links, caches de tinta nítida/baixa resolução, miniaturas, transmissões e exportações PDF/`.sdocx`. Camadas de destino ocultas ou bloqueadas recusam conteúdo novo com uma explicação curta. Fita e áudio ficam sempre acima de todas as camadas; imagens de papel da página permanecem no fundo e visíveis.
- **Compatibilidade e desempenho:** camadas são metadados opcionais no manifesto nativo `.pnote`/`.pcanva` (`layers`, `active_layer` e `layer` por item apenas quando diferente de zero). Arquivos que nunca usaram camadas mantêm os bytes antigos e são lidos como uma única camada padrão por versões anteriores; IDs desconhecidos ou malformados são adotados com segurança ao carregar. Com a camada única padrão, desenho/culling/cache mantêm os caminhos rápidos de tempo constante originais, e a filtragem por camada só ocorre quando há várias camadas.

### Borracha

- **Traço** remove itens inteiros; **Área** corta traços/formas tocados (e os divide em fragmentos); **Laço** remove o que o laço desenhado envolve.
- Os filtros **O que apagar** abrangem tipos de item: toda tinta, caneta/marca-texto/formas/caixas de texto/imagens/tabelas/fita/áudio/adesivo/marcação do Math Studio, conforme suportado.
- **Aumentar com a velocidade** amplia a borracha em movimentações rápidas; **Tamanho** define o raio; **Escala** mantém o raio na tela constante; **Voltar à anterior** retorna à caneta anterior após apagar; **Rabiscar para apagar** permite que a caneta ativa rabisque para apagar sem trocar de ferramenta; o **apagamento de marcações de texto em PDF** permite remover marcações em notas com base em PDF.
- Marca-textos retos são cortados com Área em vez de removidos por inteiro. Gesticulações de apagar reparam apenas as faixas de raster afetadas de forma incremental e usam consultas de índice espacial para testes de acerto.

### Formas e encaixe

- As categorias do seletor de formas incluem linhas/setas/conectores, geometria básica, polígonos/polilinhas, estrelas/balões/nuvens, cilindros/tabletes/cubos, fluxogramas, **UML**, **Circuitos**, **Lógica**, gráficos de função e curvas suaves. As opções de tabela também ficam acessíveis nas configurações de Forma.
- Opções: proporções **Perfeito** (quadrados/círculos), **do centro**, preenchimento, contorno, traço/espaço, cantos, setas/extremidades de linha, neon/brilho e conectores. As formas encaixam a rotação no passo configurado e permanecem dentro de notas adesivas quando aplicável.
- **Segure parado para encaixar:** com *Encaixar traços segurados em formas* ativado em Configurações → Caneta e stylus, pausar no fim de um traço à mão livre o converte em uma forma limpa reconhecida (linha, retângulo, círculo, elipse, polígono, polilinha, curva suave ou gráfico de função). Uma linha reta encaixada continua editável por suas extremidades até levantar a caneta. A Régua também suporta encaixe ao segurar para virar forma.
- **Régua:** mova, gire, redimensione, segure linhas retas/encaixe e transfira ângulos; ela fica livre da barra superior e limpa ao fechar. Um giro rápido encaixa a régua nos eixos.
- **Conta-gotas:** amostra cores do conteúdo da página ou da interface com uma lupa; desarma de forma limpa ao sair do estado de ferramenta/sobreposição.

### Seleção, laço, transformações e área de transferência

- **Selecionar** usa **Laço** por padrão; toque no botão Selecionar armado para abrir seu modal. Alterne entre **Selecionar** e **Laço**, filtre tipos de item, exija **Somente itens totalmente envolvidos**, use **Círculo para selecionar**, **Voltar à anterior**, **Ajustar às margens** (notas) e **Ajustar rotação** com **Passo** Desativado/1°/15°/30°/45°/90°/180°.
- Itens selecionados podem ser movidos, redimensionados, girados, espelhados, reestilizados, agrupados, reordenados, copiados, recortados, duplicados, excluídos, bloqueados ou vinculados. A barra flutuante de seleção é configurável: toque para mostrar/ocultar ações e pressione-arraste entre a barra e seu menu de 3 pontos (renomear/salvar/compartilhar/desvincular áudio, legendas, rótulos, links, agrupamento, corte, destinos matemáticos, ações de tabela etc.).
- O diálogo **Tamanho** trata seleções de tamanhos mistos por largura/altura/porcentagem e trava a proporção quando solicitado. A interface de seleção adapta o contraste ao papel por baixo. Itens em movimento podem encaixar nas margens da página ou em uma grade; imagens/formas com legendas se movem juntas.
- Copiar/recortar usa a área de transferência do Android mais a área de transferência interna de itens do aplicativo; colar um item nomeado cujo nome já existe cria `Name (2)` (e encontra um nome livre em pastas/itens); a inspeção da área de transferência usa a descrição do clipe em vez de consultar o provedor a cada toque.

### Texto, fluxo rico, Markdown, código e matemática

- **Texto:** texto nativo de página com fonte, tamanho, cor, realce, negrito/itálico/sublinhado/tachado, alinhamento, links e matemática inline/em destaque. O modal Texto alterna independentemente **Atalhos Markdown**, **Detectar equações** (`$...$`, `$$...$$`, `\(...\)`, `\[...\]`), **Comandos de barra** e **Traduzir títulos de destaques**.
- **Caixa de texto:** caixa de layout de fluxo rico em notas paginadas e telas infinitas. Os padrões para novas caixas (Fonte, Tamanho, Cor/Auto, Preenchimento, Borda, Espessura, Cantos Retos/Arredondados/Suaves/0–48) são definidos no modal Caixa de texto armado; **Editar texto** abre uma caixa selecionada e **Alterar estilo** aplica controles de moldura a ela. Tocar e arrastar dimensiona uma nova caixa; um toque com largura automática cria uma caixa que cresce. Links de caixa são mantidos em PDFs e correspondências de busca.
- **Mecanismo de fluxo:** texto digitado, marcadores, listas ordenadas, listas de verificação, citações/chamadas, títulos, réguas, blocos de código, tabelas, quebras de página e fórmulas inline são parágrafos em um mecanismo compartilhado de refluxo. O refluxo da tela infinita roda fora da thread em snapshots desanexados; caixas de texto rasterizam em níveis de densidade de zoom de 1×/2×/4×.
- **Comandos de barra:** digite `/` no início de uma palavra para títulos, corpo, marcadores, listas ordenadas, tarefas, citação, tipos de chamada, código, tabela (`/table 3x4`), quebra de página, tamanho/cor do texto, matemática, data e hora.
- **Blocos de código:** realce tree-sitter para ASM, Bash, C, C++, CSS, Diff, Dockerfile, Go, HTML, Java, JavaScript, JSON, Kotlin, Lua, PHP, Python, Rust, TOML, TypeScript, XML e YAML. Configurações → Texto e código escolhe o idioma padrão de Colar como código e importa um tema Helix `.toml` compatível; blocos de código usam fonte monoespaçada e o texto copiado preserva espaços exatos.
- **Teclado matemático:** letras gregas, operadores, modelos (frações, potências, raízes, integrais, somas, limites, matrizes), páginas ABC/Grego, páginas deslizáveis, limpar/backspace/caret/espaço/Enter e entrada de texto simples para LaTeX. Consulte [Math Studio e Calculadora](math-studio.md).
- **Tabelas:** insira pela barra de formato de texto ou `/table`; consulte [Tabelas e dados](tables-and-data.md) para todos os recursos de tabela.

### Fita, Inserir espaço, Omitir, Captura de tela e Varinha mágica

- **Fita:** toque na ferramenta Fita armada para abrir seu modal com pré-visualização ao vivo: modos Reta/Retângulo/Mão livre, padrões Sólido/Listras/Pontos/Grade, substituição de cor, Espessura (faixas/bandas), Escala e Revelar tudo/Cobrir tudo para cada fita na nota/tela. Toque em uma fita para descascar/cobri-la; a fita oculta conteúdo até ser revelada.
- **Inserir espaço:** arraste em uma página ou tela para abrir espaço e empurrar o conteúdo para o lado; arraste no sentido oposto ou use opções para fechá-lo. Amostras de cor do espaço, itens divididos ao meio, bordas e pintura de cor de traço completo/espaço/margem correspondem ao comportamento Sponka. O espaço inserido pode ser desfeito e persiste na nota. Faixas de espaço em branco podem ser recolhidas por Omitir.
- **Omitir (somente notas paginadas):** enquanto armada, uma caneta pairando pré-visualiza a linha de corte. Arraste um intervalo vertical para recolhê-lo atrás de um marcador de linha dupla e puxar o conteúdo seguinte para cima. Traços/itens ocultos, faixas de fundo/texto de PDF, fluxo digitado e faixas em branco de espaço inserido permanecem salvos; tocar no marcador ou em sua seta mostra/oculta o conteúdo omitido no lugar, e seu × restaura/remove a omissão. As opções definem a cor da faixa do marcador (amostras de espaço) e se itens atravessados são divididos ou permanecem inteiros. O estado e desfazer/refazer são salvos com a nota.
- **Captura de tela:** arraste um retângulo em uma nota paginada para congelar uma região; arraste suas oito alças para redimensionar ou arraste dentro para mover; use **Copiar como imagem**, **Duplicar** ao lado da captura ou **Compartilhar** na barra flutuante. Um dedo pode ajustar a captura, e as alças permanecem ativas durante o gesto.
- **Varinha mágica:** tinta temporária que desaparece para marcas efêmeras; ela nunca persiste após o desaparecimento configurado.

### Pan e zoom

- **Ferramenta Mover:** toque em Mover armada para abrir seu modal: alternâncias **Mover ao longo de** X/Y/Zoom, **Sensibilidade** 1–10, **Deslize** e Redefinir. Dois dedos movem a partir de qualquer ferramenta. O bloqueio de zoom opcional pode restringir o pan com um/dois dedos dependendo de Configurações → Toque e teclas.
- **Zoom:** pinça, botões de zoom da barra de ferramentas, menu de zoom com zooms favoritos salvos, Ajustar largura/página, Ajustar tudo na tela e opção de barra de zoom persistente. Os limites de zoom de nota são configurados por dispositivo em Configurações → Notas (limites de tela separados: padrão 2%–6400%; limites de nota 20%–1600% quando ativados). Uma pílula de zoom/bloqueio aparece durante a pinça.
- **Rolagem automática:** disponível no menu Visualizar com controle de velocidade; velocidade oculta quando desativada.

## Links e navegação

O Polars separa três comportamentos de link:

- **Links de nota:** **Inserir → Inserir link da nota…** coloca um cartão de botão com tema que abre outro `.pnote`/`.pcanva` ou uma página/coordenada desta nota. Tocar abre em uma nova aba ou painel dividido dependendo do contexto. Auto-links podem apontar para uma coordenada de página escolhida usando um seletor de marcador com navegação por pan/zoom/rolagem/índice, X vermelho para cancelar e visto verde para confirmar; a inserção com pressionar e segurar ancora na página onde solicitado. Os rótulos dos botões quebram linha e centralizam seu rótulo/resumo de página completo sem truncamento/corte e mantêm proporção travada. Os links persistem na nota; arestas para outras notas contribuem para o **Grafo**, um cache reconstruível repovoado a partir de notas abertas/releituras do Grafo.
- **Pilha de voltar:** saltos de auto-link de nota e links clicáveis de PDF são empilhados em uma pilha de voltar compartilhada, para que Voltar retorne pelos locais visitados em ordem sem sair da nota. Tocar em um botão de voltar normal que fecha o painel usa o caminho normal de fechamento protegido.
- **Links clicáveis:** selecione texto em fluxo e use a ação de link da barra de formato, selecione um item e use **Adicionar/Editar link**, ou selecione texto de PDF e escolha a ação de link. Um link clicável abre um **site** (ou `mailto:`) ou salta para um **local nesta nota**; links de coordenada usam o mesmo seletor de marcador. Links clicáveis são preservados em itens de tela infinita, nos codecs de documento/tela, na sincronização, na exportação de PDF/anotações de link e nas atualizações de busca/índice. Na seleção de texto de PDF, o ícone de nota cria um link de nota e o ícone de corrente cria um link clicável. Menus de pressionar e segurar/overflow esclarecem os tipos de link e corrigem links obsoletos automaticamente.

## Páginas, PDFs e leitura

- **Páginas:** adicione, duplique, exclua, reordene, gire, redimensione/altere o tamanho da página e misture páginas em retrato/paisagem. Estilos/modelos de página definem cor do papel, pauta/padrão (linhas, grade, pontos, personalizado, imagens), margens e formato da página. Visibilidade da borda da página, margens laterais e cores de espaço/margem do fundo são configuráveis.
- **Modelos:** mais de 20 modelos de página integrados, além de arquivos `.xtemplate` importados, modelos derivados de imagens, modelos gerados por IA a partir do guia integrado e modelos reutilizáveis de nota/tela salvos no menu do explorador.
- **Notas com base em PDF versus notas editáveis:** a importação de destino/aplicativo traz PDFs como notas com base em PDF (vetor/página renderizados pelo PDFium, com anotações de tinta/formas/texto/realce/sublinhado/tachado/comentário/link) ou os converte em notas editáveis do Polars. A verificação automática de pastas importa arquivos `.pdf` ao lado de notas existentes silenciosamente como notas com base em PDF; importações manuais seguem a política Perguntar / manter como PDF / converter em nota em Configurações → Início e arquivos. Se um PDF mudar em outro aplicativo, o Polars pergunta qual versão manter.
- **Filtros e anotações de PDF:** inverter, sépia, contraste, brilho, multiplicar, tela e manter imagens fora da inversão são por tema (padrões claro/escuro) e por nota; seleção/anotação de marcação, acompanhamento de links, miniaturas de páginas, marcadores, navegação por índice e marcadores de exportação derivados de títulos.
- **Modo Leitor / somente leitura:** o modo Leitor bloqueia uma nota para navegação, busca, zoom e ilhas de leitura. O leitor somente leitura separado abre arquivos MD, DOCX, PPTX, XLSX, CSV e PDF em um WebView sem scripts e com rede desativada, com localizar/zoom/claro-escuro e conversão em notas editáveis ou PDF impresso/exportado. Arquivos não suportados/truncados falham com segurança.
- **Exportação de PDF:** a saída vetorial usa caminhos PDFBox/PDFium: traços são gravados como caminhos/grupos vetoriais (marca-texto/tinta translúcida preservados), texto como texto selecionável com links/marcadores, equações/imagens incorporadas; a exportação multipágina roda em um serviço em primeiro plano e grava por um caminho de commit preparado. Uma nota também pode ser incorporada dentro de/atualizada em um PDF (PDFs protegidos por proprietário são suportados) e páginas de PDF podem ser compartilhadas após liberar atualizações de página pendentes.
- **Miniaturas de página e memória:** camadas paginadas são armazenadas em cache como faixas de largura total sob um orçamento de memória (automático = 12 telas limitado a 1/16 da RAM, piso de 64 MiB; manual em passos de MiB até 1/4 da RAM e 1.024 MiB), compartilhadas por painéis divididos e recicladas na remoção. O cache em disco de miniaturas é limitado.
- **Telas infinitas:** movimento em qualquer direção, visão geral em minimapa (alternância persistida), pontos de referência nomeados salvos, estilos de fundo (padrão/espaçamento/cor/opacidade/cor do papel/inverter), faixa de zoom da tela, itens armazenados em coordenadas de mundo, corte por grade espacial por quadro, refinamento de traço vetorial/LOD e instâncias independentes do Math Studio/notas adesivas/caixas de texto/tabelas/links.

## Atalhos de teclado, stylus e gestos

- Teclas padrão de ferramenta em notas paginadas: `P` Caneta, `C` Caligrafia, `H` Marca-texto, `E` Borracha, `V` Selecionar, `L` Laço, `S` Forma, `T` Texto. Teclas de direção/Page viram páginas; `Home`/barra lateral e abas têm suporte a atalhos; `Ctrl+Z`/`Ctrl+Y` (`Ctrl+Shift+Z`) desfazem/refazem; `Ctrl+S` salva; `Ctrl+Shift+T` reabre a última aba fechada; outros atalhos controlam páginas, zoom, tela cheia e painel de chat. Os mapeamentos de teclas são configuráveis em Configurações.
- **Suporte a stylus:** Samsung S Pen, OnePlus Stylo, Xiaomi Focus Pen Pro, Redmi Smart Pen (2 botões laterais), Positivo Vision Pen, HONOR Magic-Pencil 4s, Huawei M-Pencil 3, Lenovo Tab Pen Plus, além de mapeamento genérico Android de botão/hover/toque duplo, deslocamento/calibração da stylus e caminho de baixa latência Onyx BOOX. Toques de dois/três/quatro dedos e virada de página por tecla de volume são configuráveis.
- **Hover e botões laterais:** atribua Ferramenta ao segurar (Borracha/Mover/Selecionar/Nenhuma) e Ação ao clicar (Desfazer/Refazer/alternâncias/Página anterior/Configurações da ferramenta/Ocultar abas/Depuração/Nenhuma) por botão; alternância de trabalho por hover para Borracha/Mover.

## Limites e solução de problemas

- **Rejeição de palma:** desenhar com stylus rejeita toques da palma; um dedo move/zoom quando Desenhar com o dedo está desativado. Se o desenho ficar lento ou piscar em um dispositivo, tente desabilitar o front buffering em Configurações → Dispositivo.
- **Deslocamento da tinta da stylus:** execute a Calibração da stylus ou ajuste os deslocamentos X/Y em Configurações → Caneta e stylus.
- **PDF em branco/incorreto:** PDFs são renderizados pelo PDFium integrado; verifique se o arquivo abre no Leitor e inspecione filtros/inversão de página. Arquivos corrompidos são rejeitados em vez de sobrescrever uma nota.
- **Conteúdo omitido desapareceu:** ele está oculto, não excluído. Arme Omitir e toque no marcador/seta para revelar, ou remova a omissão com ×. Faixas em branco de espaço inserido retornam quando reveladas/restauradas.
- **Alterações da nota não salvas:** notas fora da árvore de pastas concedida são editadas na memória e exigem Salvar como/comportamento de retenção; notas em pastas salvam automaticamente após 1,2 s de debounce. Verifique o título/indicador de status e use Ctrl+S/guarda de fechamento.
- **Lacunas em tabelas/links:** consulte [Tabelas e dados](tables-and-data.md) e [Math Studio e Calculadora](math-studio.md); [Chat com LLM e ferramentas de VLM](llm-and-vlm-tools.md) cobre recursos de IA.
