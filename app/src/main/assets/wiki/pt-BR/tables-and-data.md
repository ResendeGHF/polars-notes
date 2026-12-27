# Tabelas e dados

O Polars tem dois sistemas de tabela que compartilham estilo e fluxos de dados:

1. **Tabelas nativas de tela/página (`TableItem`)** desenhadas diretamente em uma página paginada com a ferramenta **Tabela**. São objetos móveis/redimensionáveis com células editáveis, operações de linha/coluna, conversão por OCR e integrações com dados/matemática.
2. **Tabelas de fluxo (`FlowTable`)** incorporadas dentro de texto de fluxo digitado ou caixas de texto rico. Elas refluem com os parágrafos, participam da seleção/caret/IME/desfazer do texto e são inseridas pela barra de formato de texto ou `/table`.

Ambos usam a mesma linguagem de superfície sólida derivada do tema e as mesmas regras de apresentação numérica. Esta página explica os controles, o fluxo de dados e os detalhes técnicos.

## Ferramenta de tabela nativa

### Popup de configurações

Toque em **Tabela** na barra de ferramentas da nota. Tocar novamente no botão Tabela armado abre o `TableConfigPopup` real:

- Os steppers **Colunas** e **Linhas** escolhem a grade criada pelo próximo arrasto (limitados a 1–64 linhas/colunas no modelo nativo; tabelas de fluxo usam padrão 3×3 com limite de inserção de 60×12).
- **Cor** segue por padrão a cor de tinta da barra de ferramentas ou pode ser fixada em uma cor explícita.
- **Largura**, **estilo/raio dos cantos**, **linhas**, **preenchimento**, borda/traço/espaço e opções de brilho/neon estilizam a tabela. Preenchimento/borda podem ser aplicados apenas às linhas ou colunas escolhidas nas barras da tabela; substituições de preenchimento/borda no nível da célula são suportadas quando linhas/colunas são escolhidas.
- **Concluído/toque fora** fecha o popup e arma a ferramenta Tabela.

### Criando e editando

- Arraste um retângulo na página com Tabela armada. A tabela é criada ao soltar com as linhas/colunas escolhidas; uma pré-visualização acompanha o arrasto.
- **Edição de célula em linha:** toque (ou toque duas vezes/pressione e segure, conforme suportado) em uma célula para abrir o editor de célula no local na grade. O editor usa o mesmo tamanho de fonte/espaçamento interno da célula renderizada, confirma ao tocar fora/em outra célula e registra uma etapa de desfazer quando o texto muda. Tinta em uma célula pode ser convertida pela planilha de células.
- **Barras de seleção:** selecione uma tabela para revelar ações rápidas: **Editar células da tabela**, **Enviar para o Laboratório de dados**, **Enviar tabela para Matriz**, **Ler células da tabela** (quando há tinta manuscrita presente), além de controles de cor/preenchimento/borda/brilho/largura/layout. As barras da tabela permitem escolher uma linha ou coluna inteira para estilizar, inserir/excluir linhas/colunas e arrastar alças para reordenar/redimensionar. Arrastar divisores de coluna/linha ajusta larguras/alturas; arrastar o canto/bordas redimensiona a tabela.
- **Operações de linha/coluna:** adicione/remova linhas e colunas, insira acima/abaixo/à esquerda/à direita, reordene por arrasto e redimensione. Limites evitam grades descontroladas (`MAX_LINES = 64` por dimensão no nativo; tamanho mínimo de célula de 12 px de página).
- **Bloquear/copiar/excluir:** tabelas se comportam como outros itens para mover, copiar/recortar/colar, bloquear, duplicar, excluir, vincular e agrupar. Podem ser incluídas em transformações de seleção; transformações de rotação/redimensionamento mantêm o texto na vertical e legível.

### Aparência e renderização

Tabelas nativas e tabelas de fluxo derivam sua aparência padrão de `TableVisualLook`:

- `surface` = fundo do tema/cartão sólido opaco;
- `headerFill` = mistura sólida da superfície em direção ao destaque (mais forte em temas escuros);
- `bandFill` = superfície sólida clareada para linhas de corpo alternadas;
- `separator` = mistura sólida de destaque/superfície para linhas de grade internas;
- `outerBorder` = borda/moldura externa sólida derivada do destaque;
- `accent` = destaque do tema usado como base de tonalização.

Todo preenchimento é **opaco**; linhas alternadas são tons sólidos da superfície, não faixas transparentes sobre papel/tinta. Um **Tom** explícito da tabela reconstrói a mesma família sólida a partir do tom escolhido via `TableVisualLook.withTint(tint)` (cabeçalho e linhas de destaque mudam; preenchimentos permanecem opacos). Cor de linha, preenchimento, borda, estilos por célula e neon/brilho escolhidos pelo usuário ainda têm precedência onde definidos. As linhas de grade das células nativas usam o tom de separador (78% da largura do traço, no mínimo 1 px) com uma moldura externa de destaque por padrão.

### Apresentação numérica e transbordo

As células de tabela nativas usam um único **alinhamento à direita** consistente para cada linha (incluindo o cabeçalho). Renderização em uma célula:

1. Meça o texto no tamanho base da fonte da célula, limitado pela altura da célula.
2. Se o texto for mais largo que a largura interna da célula (menos o espaçamento interno), reduza a fonte até um mínimo de 7 px de página para caber decimais/números longos.
3. Se ainda não couber, substitua o texto visível por marcas `#` no estilo de planilha preenchendo a largura disponível, em vez de cortar dígitos, quebrar linha ou mostrar `...`/glifos parciais. O valor real armazenado permanece inalterado no modelo e aparece no editor/saída de cópia.

As métricas de texto são medidas com o mesmo `TextMeasurer` usado para desenhar, então medição e pintura concordam entre zooms/exportações. Tabelas de fluxo usam a mesma política numérica/alinhamento quando aplicável e compartilham `TableStyle` (bordas, espaçamento interno, largura de linha, cabeçalho, linhas em faixas, tonalização).

## Tabelas de fluxo (fluxo de texto)

### Inserindo

- Em texto rico, use a ação **Tabela** da barra de formato ou digite `/table` (opcionalmente `/table 3x4` ou `/table 3×4`) no início de uma palavra.
- A planilha `TableDialog` mostra uma pré-visualização ao vivo, steppers de linha/coluna e controles de estilo:
  - **Bordas:** Todas, Externa, Horizontal, Nenhuma.
  - **Espaçamento interno:** 0–24 pt (padrão 4 pt).
  - **Largura da linha:** 0,25–6 pt (padrão 0,75 pt).
  - **Cor da linha:** Automático (separador do tema) ou cor explícita.
  - Alternâncias **Linha de cabeçalho** e **Linhas em faixas**; quando qualquer uma está ativada, um seletor de cor **Tom** é oferecido.
  - **Padrão para novas tabelas** salva o tamanho/estilo atual como padrão para inserções futuras; **Redefinir** restaura os padrões de fábrica.
- Tabelas não podem ser aninhadas dentro de tabelas; inserir dentro de outra tabela é impedido. Tabelas dentro de caixas de texto são suportadas onde o layout de fluxo permite; quebras de página pulam células de tabela.

### Editando e estrutura

- Coloque o caret em uma célula e digite; Tab/Shift+Tab ou navegação por setas movem entre células; Enter cria uma nova linha em uma célula ou uma nova linha de tabela dependendo do contexto. Backspace/Delete editam o texto; ações de tabela cuidam da exclusão de linha/coluna/tabela.
- Selecionar uma tabela ou colocar o caret dentro dela abre a interface/menu de contexto de edição da tabela com **Editar tabela** (adicionar/excluir/reordenar linhas/colunas e alças de redimensionamento), **Estilo** (reabre `TableDialog` nesta tabela), excluir e ações relacionadas. Alças de redimensionamento alteram frações de largura de coluna (mínimo 2% por coluna, largura da tabela de 10%–100% da coluna de texto) e alturas mínimas de linha.
- Todas as mutações da tabela são registradas como uma etapa de desfazer `FlowTableEdit`; pré-visualizar um estilo enquanto o diálogo está aberto é confirmado como uma etapa de desfazer quando o diálogo fecha.
- O texto da célula de tabela de fluxo é conteúdo comum de parágrafo de fluxo marcado com posições de célula (`cellStart`/`CellIndex`), então layout de linha rico, seleção, composição por IME, desfazer/refazer, estilo Markdown/LaTeX/código e renderização de PDF/exportação funcionam pelo mecanismo de fluxo compartilhado.

## Caligrafia e OCR em células de tabela

Tabelas nativas podem ler valores manuscritos:

- Selecione uma tabela (ou desenhe/escreva valores em suas células) e use **Ler células da tabela** (barra de seleção/menu da tabela) ou **Enviar tabela para a Calculadora de Matriz** quando as células ainda contiverem caligrafia. O Polars localiza tinta sobrepondo-se a cada célula, consome apenas a tinta reconhecida e aplica os valores resultantes atomicamente como uma edição desfazível.
- **Modo de reconhecimento:** células de tabela usam reconhecimento rápido de texto simples, e não o transcritor geral de fórmulas. Valores são interpretados com prioridade numérica; frações comuns (`1/2`, `a/b`, frações numéricas empilhadas normalizadas) são achatadas para `a/b`; decimais, sinais, notação científica e texto simples são preservados. Células vazias/ilegíveis permanecem intocadas ou são informadas.
- **Posicionamento/correspondência:** traços são associados à célula/grade mais próxima usando limites de célula e centróide/cobertura do traço; entradas de vários traços dentro de uma célula são combinadas; rabiscos dispersos fora das células são ignorados. Chaves de cache incluem tabela/versão e revisão da tinta reconhecida, para que uma edição de tabela invalide conversões obsoletas.
- **Idioma/modelo de OCR:** o reconhecimento de células de tabela usa o **Idioma de reconhecimento de caligrafia** configurado (`Configurações → OCR`, padrão `pt-BR`) com ML Kit Digital Ink em modo de texto simples, em vez do modelo de fórmulas. Roda localmente/offline depois que o modelo desse idioma é baixado; o download do modelo segue o comportamento padrão do ML Kit descrito em [Estudo, OCR, caligrafia e IA](study-ai.md). Células com tinta dentro de uma tabela também são agendadas automaticamente cerca de 900 ms após levantar a caneta (a menos que uma edição de célula esteja ativa ou o traço ainda esteja em movimento), e os traços consumidos são substituídos apenas se ainda estiverem presentes quando o OCR terminar.

## Planilha de edição de células e integração de dados

**Editar células da tabela** abre uma planilha grande no estilo Sponka para a tabela nativa selecionada:

- Campos de cartão para cada célula com steppers de linha/coluna, controles de adicionar/remover linha/coluna e entrada expressiva de células; tabelas grandes são virtualizadas/roláveis.
- **Copiar para fora:** copie a grade como **CSV**, **LaTeX** (`\begin{matrix}…\end{matrix}`/formato tabular) ou texto de tabela **Markdown**; a cópia numérica/CSV vai para a área de transferência para planilhas ou scripts.
- **Enviar para o Laboratório de dados:** converte a grade da tabela no layout de séries/tabela numérica do Laboratório de dados. Linhas/colunas se tornam séries conforme o analisador do Laboratório de dados (pares, x/y/yerr/xerr ou layout de tabela); células em branco/não numéricas são puladas ou preservadas para o modo TABLE. O Laboratório de dados pode então plotar, ajustar, suavizar e exportar um gráfico.
- **Enviar tabela para Matriz:** lê a tabela (convertendo automaticamente células manuscritas se necessário), interpreta células numéricas em uma matriz e a importa para o painel Matriz do Math Studio como uma nova matriz nomeada para expressões (`det`, `inv`, produtos, decomposições). Uma grade vazia/inválida informa um erro em linha.
- **Enviar para Matriz a partir de tabela de fluxo?** Tabelas de fluxo podem ser selecionadas/copiadas como CSV e coladas/importadas em Matriz/Laboratório de dados; as ações de seleção da tabela nativa são o caminho com um toque.

### Tabelas Python, NumPy e Polars

Saídas do tipo `table` do Notebook Python (incluindo listas/arrays aninhados, arrays/matrizes/tensores NumPy e `DataFrame`s Polars integrados) podem ser colocadas nativamente na nota/tela por **Colocar na tela**/ações de saída:

- Elas se tornam uma grade `TableItem` real com cabeçalhos/valores (ou uma tabela nativa para saídas de vetor/matriz/tensor), não uma captura de tela.
- O total de linhas da saída pode ser limitado para pré-visualização/armazenamento (linhas de pré-visualização mais metadados `total_rows`); colocar preserva as linhas/células exibidas e respeita os limites da tabela.
- A saída Markdown se torna uma caixa de texto rico; tabelas Markdown dentro dela se tornam tabelas de fluxo; LaTeX se torna caixas de fórmula; texto se torna caixas de texto editáveis; imagens se tornam `ImageItem`s redimensionáveis. Consulte [Notebook Python](python-notebook.md).

## Relação com o Laboratório de dados

O Laboratório de dados é o irmão de gráficos/análise das tabelas:

- Importe CSV/TSV/texto colado com interpretação PAIRS, XYERR ou TABLE; substitua todas as séries ou acrescente; múltiplas séries, barras de erro, estilos de linha/marcador, preenchimento, tangentes, spline, suavização e ajustes (linear, polinomial, exponencial, logarítmico, potência, gaussiano) com equações e R².
- **Enviar para o Laboratório de dados** a partir de uma tabela preserva células numéricas; células não numéricas são puladas em modos numéricos. Use o modo TABLE para manter colunas como dados rotulados.
- **Inserir gráfico** exporta o gráfico renderizado como PNG para a nota/tela ativa; as séries de dados do gráfico permanecem no snapshot do Laboratório de dados do Math Studio.
- Consulte [Math Studio e Calculadora](math-studio.md#data-lab-tab) para sintaxe, escala, marcações, paleta e detalhes de ajuste.

## Persistência e exportações

- Tabelas nativas são itens `table` nos manifestos `.pnote`/`.pcanva`: geometria, contagens de linhas/colunas, texto das células, larguras de coluna/alturas de linha, aparência/estilo (traço/brilho/preenchimento/traços), estilos por célula e metadados opcionais de OCR/corte sobrevivem a salvar/carregar, sincronização com companheiro, área de transferência, desfazer e exportação em PDF/imagem. Tabelas dentro de pastas criptografadas são criptografadas com a nota.
- Tabelas de fluxo fazem parte do modelo de fluxo do documento (snapshots `paragraphs`/`FlowTable`): larguras, alturas mínimas de linha, `TableStyle` (espaçamento interno, cor/largura da linha, bordas, cabeçalho, faixas, tonalização) e fração de largura da tabela. Estilo/tonalização são salvos na nota e usados pela exportação em PDF, conversão de texto para caligrafia e busca/seleção.
- **Limites:** tabelas nativas têm no máximo 64 linhas × 64 colunas; os padrões de inserção em fluxo expõem até 60 linhas × 12 colunas; OCR/importação/cópia de formato limitam linhas/colunas para evitar cargas patológicas. Valores de célula extremamente longos são armazenados literalmente, mas exibidos com redução/`#`; alargue a coluna ou use a planilha de células para inspecionar/copiar o valor completo.

## Solução de problemas

- **Números mostram `#`:** a coluna é estreita demais até mesmo no mínimo de ajuste de 7 px. Alargue a coluna, reduza o espaçamento interno/fonte ou abra **Editar células da tabela** para ver/copiar o valor completo. Esse é o comportamento intencional de transbordo de planilha, não perda de dados.
- **Caligrafia não reconhecida:** verifique se a tinta está dentro das células e use **Ler células da tabela** com a tabela selecionada. Traços muito claros/sobrepostos ou rabiscos não numéricos podem ser pulados; troque o idioma de OCR em Configurações → OCR se necessário. Você sempre pode digitar ou colar valores no editor de células.
- **Enviar tabela para Matriz desativado:** selecione a tabela (ou tinta conversível em células) primeiro. Verifique se as células contêm valores numéricos; grades somente de texto falham na conversão para matriz.
- **Tabela de fluxo não criada:** `/table` só funciona no início de uma palavra com comandos de barra ativados e fora de uma caixa de texto se a caixa não permitir tabelas; use a ação de tabela da barra de formato ou uma caixa de texto de nota.
- **Linhas alternadas parecem sólidas, não transparentes:** essa é a superfície de tema intencional no estilo Sponka. Altere a tonalização/linha/preenchimento da tabela no diálogo da tabela; os temas derivam tons opacos automaticamente.
- **Texto da tabela cortado após exportação:** exportações usam o mesmo layout de redução/`#`; alargue colunas ou reduza o texto antes de exportar imagens/PDFs.

## Páginas relacionadas

- [Notas, desenho e páginas](notes-and-drawing.md) — contexto da ferramenta de tabela, seleção, barra de formatação, exportação de PDF.
- [Math Studio e Calculadora](math-studio.md) — sintaxe de expressões e fluxos de Matriz e Laboratório de dados.
- [Notebook Python](python-notebook.md) — geração de tabelas nativas e imagens a partir de Python/Polars/NumPy.
- [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md) — `math_matrix_insert_result`, `math_data_*` e `math_python_run_cell` com `place_tables=true`.
