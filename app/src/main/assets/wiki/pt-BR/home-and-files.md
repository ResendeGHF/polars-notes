# Início, arquivos, importação e exportação

## Início e barra lateral

Início é o navegador de arquivos e a raiz do app. A barra lateral leva a coleções e ferramentas:

- **Início** — a pasta de notas.
- **Recentes** — notas e telas abertas recentemente.
- **Modelos** — modelos salvos de nota e página, inclusive criados a partir de imagens ou arquivos `.xtemplate`.
- **Fixados** — pastas fixadas na barra lateral.
- **Cores** — pastas/arquivos agrupados por cores.
- **Arquivos** — toda a árvore de armazenamento.
- **Sincronização** — status e controles do Google Drive.
- **Lixeira** — itens excluídos pelo período escolhido.
- **Sobre** — identidade do app, **Tutorial interativo**, **Wiki**, atualizações, licenças e links do projeto.

As seções podem ser ocultadas em Configurações → Início e arquivos. O Início pode abrir na pasta raiz, na última pasta usada ou nas prateleiras Recentes e Fixados.

## Explorador e organização

- **Layouts:** lista, grade, galeria, colunas e linha do tempo. Escolha quais aparecem no seletor e opcionalmente lembre uma visualização por pasta.
- **Ordenação e exibição:** por nome, modificação, criação ou tamanho; contagem de pastas, extensões, arquivos/pastas ocultos com ponto e estilo de data.
- **Criar:** Nova nota, Nova tela, Nova pasta, pasta criptografada, modelo e importações pelo botão Novo ou menu do Explorador.
- **Ações de seleção:** mover, copiar, recortar, duplicar, mesclar notas, renomear, excluir, fixar, marcar cor, compartilhar, salvar cópia, exportar e converter arquivos do leitor em notas.
- **Busca:** filtro rápido e painel de busca encontram arquivos por nome, metadados, texto, resumos, palavras-chave e tags. A busca por nome/palavras-chave do explorador usa um índice invertido local normalizado (atualizado incrementalmente a partir dos metadados das pastas), então responde rápido mesmo em bibliotecas muito grandes. Resultados podem abrir direto ou filtrar o explorador.
- **Lixeira:** itens excluídos ficam pelo número de dias escolhido (ou para sempre); restaure ou esvazie permanentemente. Abas de arquivos excluídos fecham automaticamente.
- **Nomes de cores:** Configurações → Início e arquivos permite nomear cada código de cor para rótulos legíveis.

## Criar e importar

- **Nova nota:** escolha modelo, estilo/tamanho/orientação de página, cor e modelo opcional gerado por IA.
- **Nova tela:** escolha padrão/tamanho/cor de fundo; telas são infinitas.
- **Importar para nota existente:** anexe imagens, PDFs, arquivos ou páginas digitalizadas.
- **Importar arquivos:** PDF, imagens, TXT, Markdown, formatos Office (DOCX, PPTX, XLSX), CSV, HTML, EPUB, RTF, Samsung Notes `.sdocx` e modelos incluídos.
- **Política de importação de PDF:** manter como PDF, converter em nota editável ou perguntar sempre (Configurações → Início e arquivos).
- **Importação automática de `.sdocx`:** quando ativada, varre a pasta de notas recursivamente ao abrir o app/mudar a pasta, converte cada arquivo Samsung Notes em `.pnote` e só apaga o original após gravar a nova nota com sucesso.
- **Arquivos de leitura:** abra MD/DOCX/PPTX/XLSX/CSV/PDF no leitor somente leitura e depois converta em nota Polars ou exporte em PDF.

## Ferramentas de inserção em nota ou tela

- **Câmera / Imagem:** tire foto ou escolha imagens do armazenamento.
- **Digitalizar páginas:** digitalização multipágina com corte automático ou quatro cantos arrastáveis, filtros Original/Cinza/Tinta/Melhorado, rotação, brilho/contraste, reordenar/excluir e inserção em cascata em páginas ou telas. Rastrear da câmera pode salvar uma digitalização filtrada ou enviar para Digitalizar traço em traços.
- **Página de imagem:** distribui imagens em páginas; insira adesivos da biblioteca.
- **Áudio:** grave ou anexe arquivos de áudio; transcrições/links podem ir para páginas.
- **Links de notas:** crie cartões de botão de um ponto da página para outras notas/telas ou páginas desta nota; abrem em nova aba ou visualização dividida e aparecem no Grafo. Os links ficam na nota, e o cache do grafo se reconstrói a partir das notas abertas e das atualizações do Grafo após reinstalação ou restauração de backup.
- **Links clicáveis:** vincule texto em fluxo, caixas/itens ou texto de PDF a um site ou a um local da nota paginada atual; links de coordenada usam o seletor com marcador na página, navegação por arrastar/zoom/rolagem, X vermelho para cancelar e visto verde para confirmar.
- **Notas adesivas:** insira post-its móveis com texto digitado e tinta livre recortada ao papel; recolha em ícone, recoloque, redimensione e edite.
- **Texto para manuscrito:** converta texto digitado, caixa selecionada, arquivos TXT/Markdown/LaTeX ou páginas PDF em traços/objetos manuscritos editáveis em novas páginas.
- **Instância do Math Studio:** insira um ícone independente de espaço matemático numa página ou tela.
- **Digitalizar páginas e Rastrear da câmera** estão detalhados em [Estudo, OCR, manuscrito e IA](study-ai.md).

## Exportação e compartilhamento

- Exporte notas/telas como **PDF**, **imagens**, **Markdown**, **LaTeX**, **`.sdocx`** ou cópias **`.pnote` criptografadas com OpenPGP**.
- A exportação PDF pode adicionar marcadores a partir de títulos e incluir notas vinculadas.
- Compartilhe arquivos com o seletor Android; o companheiro desktop pode compartilhar arquivos selecionados pela rede local.
- **Backup de configurações:** exporte/importe um zip com configurações, preferências, fontes importadas, modelos, adesivos, temas de código e ativos de aparência permitidos. Notas, pastas criptografadas, estado local do dispositivo e chaves/segredos de API não entram.
