# Início, arquivos, importações e exportações

## Início e a barra lateral

Início é o navegador de arquivos e a raiz do aplicativo. A barra lateral leva a coleções e ferramentas:

- **Início** — a pasta de notas que você selecionou pelo seletor de pastas do Android, ou o provedor **Armazenamento interno** do aplicativo (`getExternalFilesDir(null)/Notes`).
- **Recentes** — notas e telas abertas recentemente.
- **Modelos** — modelos salvos de nota/tela e modelos de página, incluindo modelos criados a partir de imagens ou arquivos `.xtemplate` importados.
- **Fixados** — pastas fixadas na barra lateral.
- **Cores** — pastas/arquivos agrupados por rótulos de cor nomeados pelo usuário.
- **Arquivos** — a árvore completa de armazenamento.
- **Sincronização** — status/controles de sincronização na nuvem (Google Drive, Nextcloud, Filen, Dropbox, WebDAV).
- **Lixeira** — itens excluídos mantidos pelo período de retenção configurado.
- **Sobre** — identidade do aplicativo, **Tutorial interativo**, **Wiki**, atualizações, licenças e links do projeto.

As seções da barra lateral podem ser ativadas/desativadas em **Configurações → Início e arquivos**. Início pode abrir na pasta raiz, na última pasta usada ou nas prateleiras Recentes e Fixados. Quando **Abrir arquivos em abas** está ativado, abrir um arquivo pode reutilizar abas ou criar novas, com histórico por aba e visualização dividida.

## Explorador e organização

- **Layouts:** Lista, Grade, Galeria, Coluna e Linha do tempo. Escolha quais layouts aparecem no seletor e, opcionalmente, mantenha uma visualização separada por pasta. As visualizações lembram ordenação/rolagem/estado da pasta; a barra lateral pode se recolher automaticamente em layouts estreitos.
- **Ordenação/exibição:** ordene por nome, modificação, criação ou tamanho; ordenação natural sensível a números nos nomes (para que arquivo 2 venha antes do arquivo 10), contagens de pastas, extensões, arquivos/pastas ocultos com ponto e estilos de data relativa/dia/data. A ordenação respeita escrita/RTL quando aplicável.
- **Apresentação de blocos:** códigos de cor de itens aparecem como bordas externas; ícones de pasta usam a cor de borda correspondente com tonalidade de seleção. Abas abertas são marcadas no explorador; estados de sincronização aparecem como selos em blocos/pastas.
- **Menu Criar (+):** Nova nota (`.pnote`), Nova tela (`.pcanva`), Usar modelo, Importar arquivo, Digitalização Trace, Traçar da câmera, Nova pasta, Nova pasta criptografada, Importar nota criptografada e fluxos de criação de arquivos. O menu Início e os menus de blocos de notas agrupam ações em submenus compactos.
- **Ações de seleção:** pressione e segure para selecionar blocos, depois use a barra de seleção mais seu menu overflow de 3 pontos: mover, copiar, recortar, duplicar, mesclar notas, renomear, excluir, fixar, rótulo de cor, compartilhar, salvar uma cópia, exportar, converter arquivos de leitor suportados, **Não sincronizar** e ações específicas de sincronização. Menus overflow também expõem Renomear, Mover para pasta, Cor, Copiar/Recortar/Mesclar, Usar em (LLM para Resumo, Converter em LaTeX/Markdown, Salvar como modelo, Converter/Importar), Exportar (PDF, `.sdocx`, OpenPGP, Salvar cópia), Visualizar, Informações do arquivo e Lixeira/Excluir.
- **Busca:** o filtro rápido e o painel lateral Buscar encontram arquivos por nome, palavras-chave, resumos, tags e texto da nota. A correspondência de nome/palavra-chave/resumo no explorador usa um índice invertido SQLite normalizado privado do aplicativo (`note_keywords.db`) com termos, trigramas Unicode e listas de postagens atualizadas incrementalmente a partir de listagens/metadados de pastas; a busca de conteúdo usa o mecanismo de busca de documentos e destaca/salta dentro das notas. O índice é um cache reconstruível excluído do backup.
- **Nomes de cores:** Configurações → Início e arquivos → Nomes de cores permite nomear cada código de cor para que os rótulos sejam significativos. Os nomes ficam em `.xnote/color-names.json`.
- **Metadados de notas:** resumos (até 4.000 caracteres) e até 32 palavras-chave (64 caracteres cada) ficam em `.xnote/metadata.json`, são editados no editor de metadados/cartão de informações compartilhado, aparecem em Visualizar/Info, são pesquisáveis e podem ser gerados por **LLM para Resumo**. Metadados de resumo/palavra-chave acompanham a pasta de notas e são criptografados dentro de cofres.
- **Lixeira:** itens excluídos vão para `.xnote/trash/` (nunca sincronizado) pelos dias configurados (0 exclui imediatamente; `TRASH_FOREVER` mantém até esvaziar). Restaure itens ou esvazie a Lixeira permanentemente; abas de arquivos excluídos fecham automaticamente. Excluir um arquivo fora de uma pasta ou com a Lixeira desativada pode excluir imediatamente.
- **Fixados/Recentes/Modelos:** fixados ficam em `.xnote/pins.json`; entradas recentes e estado da interface ficam no armazenamento privado do aplicativo; modelos ficam em `.xnote/templates/` e `.xnote/note-templates/`.

## Modelos e adesivos

- **Barra lateral Modelos:** seletor pesquisável de modelos em grade ou lista para modelos salvos de página/nota/tela. Modelos integrados incluem pautado/grade/pontos/planejador/isométrico/storyboard/música/engenharia/arte de capa e mais; arquivos `.xtemplate` podem ser importados.
- **Salvar como modelo:** salve uma nota ou tela concluída como modelo reutilizável pelo menu da nota; novas notas/telas podem começar a partir dele.
- **Modelos derivados de imagens e por IA:** fluxos Digitalização Trace/Digitalizar páginas e **Nova nota** podem criar modelos de página a partir de imagens; um assistente de IA pode gerar um modelo/estilo a partir do guia integrado se um modelo estiver configurado.
- **Adesivos/carimbos:** insira adesivos da biblioteca de adesivos; ativos de adesivos importados ficam em `filesDir/stamps` e estão incluídos nos backups de configurações. Adesivos se comportam como itens de imagem/legendas/rótulos quando aplicável.

## Criando, importando e lendo

### Nova nota/tela

- **Nova nota:** escolha um modelo, estilo/tamanho/orientação de página (A4, Letter, mm personalizado etc.), cor do papel, inversão padrão, modelo de nome de arquivo e modelo opcional gerado por IA. Configurações de página também podem ser alteradas depois por Estilos/Margens/configurações.
- **Nova tela:** escolha padrão/espaçamento/cor/opacidade do fundo, cor do papel, inversão e limites de zoom. O fundo de nova tela pode ser salvo como padrão em Estilos.

### Formatos e políticas de importação

- **Em uma nota existente:** insira imagens/fotos, **Digitalizar páginas**, páginas de imagem, PDFs, texto/arquivos, modelos, áudio e links de nota. **Inserir espaço** e **Texto para caligrafia** estão disponíveis em Inserir/ações de seleção.
- **Importação de arquivos:** PDF, imagens, TXT, Markdown, RTF, HTML, EPUB, formatos Office (DOCX, PPTX, XLSX), CSV, Samsung Notes `.sdocx`, modelos e arquivos de leitor suportados pelo seletor de documentos do Android/intents de compartilhamento.
- **Política de importação de PDF:** **Perguntar** a cada vez (padrão), manter como **PDF** ou converter para **nota** editável. Verificações de pasta importam automaticamente arquivos `.pdf` como notas com base em PDF ao lado da origem (sem diálogo), para que notas existentes acompanhem importações anteriores; importações manuais seguem a política configurada. Alterações de PDF em outros aplicativos pedem qual versão manter. Notas com base em PDF renderizam pelo PDFium e mantêm os bytes de origem incorporados; a conversão cria objetos Polars editáveis.
- **Importação automática de `.sdocx` (opcional):** Configurações → Início e arquivos → Importar automaticamente arquivos `.sdocx` verifica recursivamente a árvore de notas ao abrir o aplicativo/mudar de pasta/ativar, converte cada arquivo Samsung Notes em `.pnote` ao lado dele e exclui a origem somente depois que a nova nota é gravada com sucesso. Notas existentes com o mesmo radical são ignoradas e sua origem é mantida; falhas de análise/gravação mantêm a origem para nova tentativa. Desativado por padrão; a conversão manual continua disponível.
- **Leitor somente leitura:** abra MD, DOCX, PPTX, XLSX, CSV e PDF como documentos somente leitura em um WebView sem scripts/rede desativada, com localizar na página, zoom, modo claro/escuro, índices/links e conversão em notas editáveis ou impressão/exportação em PDF. A saída do leitor usa impressão para PDF de alta fidelidade antes da conversão em nota; arquivos não suportados relatam um erro.
- **Samsung `.sdocx`:** importa/exporta páginas, tinta, formas/tabelas achatadas, texto rico, imagens, PDFs, memorandos de voz e notas adesivas aninhadas quando presentes. Notas digitadas cujo texto fica em `note.note` importam como texto de fluxo editável com cor/realce/negrito/itálico/sublinhado/tachado por caractere e alinhamento, recuo, lista/caixa de seleção e título por parágrafo; caixas de texto preservam estilo por caractere e alinhamento por parágrafo. A exportação grava corpos de fluxo e caixas ricas como texto rico nativo da Samsung. Memorandos de voz usam metadados da nota para IDs, nomes e durações ausentes e sondam a duração real do contêiner quando disponível. Páginas e itens quebrados/não suportados são ignorados individualmente para que o restante da nota ainda importe; algumas construções (preenchimentos de formas, rotação de texto, fontes personalizadas, direção de parágrafo) continuam simplificadas na ida e volta.

## Digitalizar páginas e Traçar da câmera

- **Digitalizar páginas:** digitalização de documentos de várias páginas em **Inserir → Digitalizar páginas**, uma fonte de seletor de fotos/câmera ou o menu de pressionar e segurar da página/tela em um ponto escolhido.
- **Capturar e cortar:** adicione páginas da câmera ou galeria; detecte automaticamente os limites da página ou arraste os quatro cantos com uma lupa; ajuste a perspectiva. Cada página mostra uma pré-visualização ao vivo.
- **Filtros e ajustes:** filtros Original, Cinza, Tinta e Aprimorado; controles de brilho/contraste; giro de um quarto; reordene e exclua páginas antes da inserção.
- **Inserção:** as páginas viram imagens filtradas na nota paginada atual ou em cascata na tela a partir do ponto alvo. Digitalizações são ativos de imagem comuns na nota/tela e podem ser anotadas ou rastreadas posteriormente.
- **Traçar da câmera:** foto → correção de perspectiva pelos cantos → filtrar/clarear/contraste/inverter/aprimorar → salvar como nota de digitalização filtrada ou entregar diretamente a **Traçar digitalização em traços** para tinta vetorial editável. Consulte [Estudo, OCR, caligrafia e IA](study-ai.md).

## Áudio e mídia

- Grave áudio nas ações `+`/Inserir; gravações são anexadas a páginas, sincronizadas com a reprodução de tinta e exibidas com interface de forma de onda/reprodução. O áudio pode ser renomeado, salvo, compartilhado ou desvinculado nos menus de seleção; gravações permanecem no pacote/ativos da nota.
- Insira imagens/fotos/adesivos; corte imagens; legendas agrupam-se com sua imagem/forma; hiperlinks/links clicáveis funcionam em itens e texto. A gravação/reprodução em segundo plano tem um serviço em primeiro plano; a reprodução de áudio fecha quando não é mais necessária.

## Exportações, compartilhamento e backups

- **Exportações:** PDF (tinta vetorial, texto selecionável, links, marcadores, marcadores opcionais a partir de títulos e notas vinculadas), imagens/imagens de página, Markdown, LaTeX, `.sdocx`, `.pnote` criptografado com OpenPGP, cópias `.pnote`/`.pcanva` e arquivos de áudio. A exportação de PDF multipágina roda em um serviço em primeiro plano.
- **Compartilhamento:** folha de compartilhamento do Android para arquivos/páginas/imagens/texto/áudio; o companheiro de desktop pode compartilhar arquivos selecionados pela rede local com políticas por companheiro. Os diálogos **Compartilhar páginas** suportam seleção de páginas e saída em PDF/imagem.
- **Notas criptografadas:** exportação/importação OpenPGP em Configurações → Segurança e Início `+` → Importar nota criptografada; a original permanece inalterada. Consulte [Sincronização, segurança, backups e atualizações](sync-security.md).
- **ZIP de backup de configurações:** Configurações → Dispositivo → Exportar configurações / Importar configurações armazena todas as preferências do aplicativo (aparência, barras de ferramentas, canetas, gestos, padrões, explorador, importações, sincronização, perfis de OCR/IA sem chaves, desempenho, atualizações) mais fontes, modelos, adesivos e tema de código importados. Estado local do dispositivo (URI da pasta de notas, fixados, recentes, visualizações por pasta, sinalizadores de janela/sessão, sinalizadores de integração/notificação) e segredos (chaves de API, credenciais de nuvem, chaves privadas PGP, emparelhamento de companheiro, pacotes Python) são excluídos. A importação valida caminhos de entrada e aplica ao vivo; notas nunca são incluídas.
- **Pacotes de notas:** `.pnote`/`.pcanva` são ZIPs autocontidos com manifesto + ativos; copiar/compartilhar carrega imagens, áudio, snapshots do Math Studio/Python e itens editáveis. `.pnote` com PDF protegido por proprietário usa a camada de PDF suportada pelo aplicativo.

## Armazenamento, privacidade e solução de problemas

- **Permissões de pasta:** o Polars lê/escreve apenas na árvore SAF que você conceder, mais arquivos que você compartilhar/escolher e o provedor Armazenamento interno do aplicativo. Revogar/remover o acesso à pasta impede o salvamento automático; use Salvar como/cópia.
- **Salvamento automático/conflitos de salvamento:** notas/telas em pastas salvam automaticamente após cerca de 1,2 s de inatividade por gravações temporárias validadas; se outro aplicativo alterou um PDF, um diálogo de conflito pergunta qual versão manter. Abrir arquivos fora da pasta concedida se comporta como manter alterações até Salvar como.
- **Índice de busca ausente/desatualizado:** `note_keywords.db`, `note_links.db` e `llm_rag.db` são caches reconstruíveis excluídos do backup; eles são repovoados a partir de sidecars de metadados de pastas/arquivos de notas quando listados, abertos, pré-aquecidos ou atualizados. Reabra a pasta ou acione a atualização de busca/Grafo após restaurar.
- **Arquivo excluído some imediatamente:** verifique a retenção da Lixeira (`0` significa exclusão imediata) e se o arquivo estava dentro da árvore de notas gerenciada; exclusões em cofres criptografados removem entradas opacas diretamente e não são restauradas pela Lixeira em texto simples.
- **Importação automática de `.sdocx` não excluiu a origem:** a conversão falhou ou já existe uma nota com o mesmo radical; inspecione o erro/relatório e o arquivo de origem. O Polars mantém a origem até uma gravação bem-sucedida da nota.
- **Bibliotecas grandes ficam lentas:** reduzir a pré-busca de miniaturas? Os caches são limitados; as listagens de pastas usam caches de contagem e índice de palavras-chave; use filtros/busca e memória de visualização por pasta conforme necessário. Consulte [Arquitetura, formatos de arquivo e referência técnica](architecture-and-formats.md) para limites de cache/índice.
- **Exportação falha:** verifique o armazenamento livre, a validade do PDF de entrada e se há notificação/permissão de serviço em primeiro plano para exportação multipágina disponível; erros de conversão do leitor são exibidos em linha.
