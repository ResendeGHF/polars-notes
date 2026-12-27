# Wiki do Polars

Bem-vindo à documentação técnica integrada ao aplicativo. Cada página é um arquivo Markdown simples armazenado em `assets/wiki/<locale>/` e exibido somente para leitura dentro do Polars, sem acesso à rede. Os links permanecem dentro do conjunto de documentos; ações `polars://` abrem Configurações, executam novamente o guia de configuração, iniciam o tutorial interativo ou fecham a wiki.

## Comece aqui

- **[Tutorial interativo](polars://tutorial)** — tour prático guiado em arquivos temporários de prática. Destaca controles reais dos menus Início e de notas, desenho/apagamento/formas/tabelas, Configurações (incluindo políticas de LLM e VLM), pastas criptografadas e OpenPGP, Math Studio (Calculadora, gráficos, Matriz, Notebook Python, instâncias, ferramentas de LLM), ferramentas de tela, chat com LLM e a Wiki; depois descarta os arquivos de prática e restaura as configurações.
- **[Executar guia de configuração](polars://setup)** — escolha a pasta de notas e revise aparência, escrita, importações, atualizações e serviços opcionais. Isso altera apenas as configurações.
- **[Abrir Configurações](polars://preferences)** — vá diretamente para as configurações.
- **[Novidades desde o último push](whats-new.md)** — inventário completo de recursos adicionados sobre a linha de base anteriormente enviada.
- **[Arquitetura e formatos de arquivo](architecture-and-formats.md)** — layout de armazenamento, codecs, indexação, sincronização, runtime Python e limites de segurança para leitores técnicos.

## Páginas da wiki

| Página | O que cobre |
| --- | --- |
| [Novidades desde o último push](whats-new.md) | Inventário consolidado de todas as áreas de recursos adicionadas desde a última linha de base enviada: melhorias de tinta/ferramentas, tabelas/OCR, Math Studio/Matriz/Python/instâncias, ferramentas de LLM/VLM e chat, navegação/links, sincronização/Cast/segurança, atualizações e documentação. |
| [Notas, desenho e páginas](notes-and-drawing.md) | Notas paginadas versus telas infinitas, barra de ferramentas completa, canetas/marca-texto/borracha/formas/seleção/texto/fita/omitir/régua/conta-gotas, modelos de ferramentas e desfazer, links e pilha de voltar compartilhada, páginas, PDFs, modo de leitura, abas, tela infinita, atalhos e solução de problemas. |
| [Tabelas e dados](tables-and-data.md) | Tabelas nativas e tabelas de fluxo, renderização de estilo/superfície de tabela, edição de células em linha e em planilha, operações de linhas/colunas, alinhamento/transbordo numérico, OCR e frações em células de tabela, formatos de cópia, integração com Laboratório de dados e Matriz, persistência e limites. |
| [Início, arquivos, importações e exportações](home-and-files.md) | Layouts de barra lateral e explorador, índices de organização/busca, modelos/adhesivos/áudio, formatos e políticas de importação, Digitalizar páginas/Traçar câmera, exportação/compartilhamento, backups, grafo e solução de problemas. |
| [Math Studio e Calculadora](math-studio.md) | Guia técnico completo com sintaxe de expressões, calculadora, Solver, gráficos 2D/3D, Campos, Cálculo, Simbólico, Unidades, Laboratório de dados, calculadora/posicionamento de resultados de Matriz, resumo de Python, instâncias/snapshots, automação por LLM, animações, teclado matemático, exemplos resolvidos e erros. |
| [Notebook Python](python-notebook.md) | Arquitetura Chaquopy/CPython, sessões/kernels, Gerenciador de Computação, interface e células do notebook, Markdown/código, saídas ricas, arquivos de sandbox e proteção de caminhos, pilha científica integrada e camada Polars, modelo de confiança do gerenciador de pacotes, inserção de saídas em notas/telas, persistência e solução de problemas. |
| [Estudo, OCR, caligrafia e IA](study-ai.md) | OCR de caligrafia, caligrafia para matemática, caligrafia para código, perfis/funções de LLM, LLM para Resumo, manuscrito para LaTeX/Markdown, digitalização Trace e Ajuste por IA, Texto para caligrafia, formatos de requisição de IA e solução de problemas. |
| [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md) | Painel flutuante de chat, conversas, anexos, pipeline para economizar tokens, renderização de Markdown/LaTeX/código, políticas seguras Permitir/Perguntar/Negar por ferramenta, diálogo de aprovação, todos os 39 nomes/comportamentos de ferramentas do Math Studio, persistência de instância nomeada padrão, fluxos de trabalho e limitações. |
| [Sincronização, segurança, backups e atualizações](sync-security.md) | Arquitetura de sincronização Google Drive, Nextcloud, Filen, Dropbox e WebDAV, sincronização ao vivo mTLS com companion de desktop, Cast, formato 1/2 de pastas criptografadas, OpenPGP, modelo de privacidade/local-first, backups de configurações, atualizações/releases, ajuda/redefinições. |
| [Referência de Configurações](preferences.md) | Cada categoria e configuração de Configurações com padrões e faixas: Aparência, Barra de ferramentas, Caneta/stylus, Toque/teclas, Notas, Novas notas, Texto/código/fontes, Início/arquivos, Sincronização, OCR/LLM, Políticas de VLM, Segurança, Dispositivo, além de busca, redefinição e comportamento de backup. |
| [Arquitetura e formatos de arquivo](architecture-and-formats.md) | Estrutura de pacotes `.pnote`/`.pcanva`, manifesto/ativos, snapshots JSON do Math Studio, serialização do sandbox Python, arquivos sidecar, índices de busca/RAG, pipeline de PDF, planejador de sincronização e tratamento opaco de cofres, pilha de release/build e mapa do repositório. |

## Princípios de design

- **Local-first:** sem contas Polars, telemetria, anúncios ou analytics. As notas ficam no dispositivo, a menos que você ative um serviço opcional (sincronização, companion, Cast, LLM) ou as exporte.
- **Dados editáveis e vetoriais em primeiro lugar:** traços de tinta, formas, conteúdo de texto/fluxo, fórmulas, tabelas, imagens, áudio, links e estado do Math Studio/Python permanecem estruturados nos pacotes de notas; as exportações só são achatadas quando o formato de destino exige.
- **Salvamento automático com segurança:** as alterações marcam o documento como modificado, o salvamento automático passa por debounce, as gravações usam caminhos temp-snapshot→validar→substituir e gravações `.pnote` podem emendar finais do manifesto preservando ativos armazenados. Use **Desfazer/Refazer** livremente; o Histórico também cobre páginas e formatação.
- **Matemática local determinística:** calculadora, Solver, gráficos, campos, cálculo, mecanismo simbólico, Unidades, Laboratório de dados e mecanismo de Matriz rodam localmente sem rede; a camada de IA/VLM é opcional e condicionada por ferramenta.
- **Limites de confiança explícitos:** contas na nuvem, Cast/companion em LAN, provedores de LLM, pacotes Python e ferramentas invocadas por modelo são opcionais e documentados com seus fluxos de dados e limitações no repositório em `PRIVACY.md` e `SECURITY.md` e em [Sincronização, segurança, backups e atualizações](sync-security.md).

## Como ler esta wiki

- **Guias de recursos** explicam o que cada controle faz e como o estado é armazenado.
- **Notas técnicas** destacam formatos, limites, algoritmos e limites de segurança.
- **Exemplos resolvidos** usam entradas concretas e comportamento esperado.
- As seções de **Solução de problemas** listam causas comuns e correções.
- A wiki é material de referência somente leitura; ela nunca altera suas notas. Para alterar configurações, use os links destacados ou Configurações; para praticar, use o tutorial interativo.
- Se faltar uma página em português, o aplicativo usa automaticamente a página em inglês para aquele tópico.
