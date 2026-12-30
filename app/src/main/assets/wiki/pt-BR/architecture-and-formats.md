# Arquitetura, formatos de arquivo e referência técnica

Esta página é para desenvolvedores, usuários avançados e qualquer pessoa auditando como o Polars armazena, indexa, renderiza e sincroniza dados. Ela resume o modelo de nível de implementação por trás da UI.

## Pilha da aplicação

| Área | Implementação |
| --- | --- |
| UI | Kotlin, Jetpack Compose, Material 3, cartões/planilhas/diálogos derivados do Sponka |
| Plataforma | Android 8.0+ (API 26), `compileSdk`/`targetSdk` 36, apenas `arm64-v8a` |
| Build | Gradle 8.13, AGP 8.12.3, Kotlin 2.2.21, KSP; cadeia de ferramentas Docker opcional |
| Renderização nativa | PDFium embutido (`chromium/8076`) e tree-sitter 0.25.6 + gramáticas compiladas com CMake (alinhamento de página de 16 KB, flags reproduzíveis) |
| PDF | Ponte JNI do PDFium para renderização de páginas; PDFBox-Android para trabalho de exportação de documentos/fontes/vetores |
| OCR/ML | ML Kit Digital Ink Recognition (manuscrito/texto); ONNX Runtime 1.30.0 para modelos opcionais no dispositivo de matemática manuscrita (TexTeller 3.0 padrão, pix2text-mfr 1.5, PP-FormulaNet-L 1.0) e Whisper Tiny opcional de fala para texto, ou uma API de LLM personalizada configurada pelo usuário |
| Python | Chaquopy 17.2.0 + CPython 3.10; NumPy 1.23.3, SciPy 1.8.1, SymPy 1.12.1, Matplotlib 3.6.0 (Agg), Pillow 11.0.0, módulos compatíveis em Python puro Polars/Manim/Qiskit e simulador statevector compatível com Qiskit Aer embutidos |
| Cripto | Bouncy Castle 1.79 (`bcprov`, `bcpg`, `bcpkix`): Argon2id, AES-GCM, AES-GCM-SIV, OpenPGP Ed25519/Curve25519 |
| Bancos de dados locais | SQLite/Room para dispositivos/concessões do companheiro; SQLite para índice RAG de LLM local, grafo de links de notas e índice normalizado de palavras-chave/nomes |

## Modelo de documento e coordenadas

- Um documento é uma **Nota** paginada (`Document` com `Page`s ordenadas) ou um **InfiniteDocument** (lista plana de itens, fundo, visualização/viewport, pontos de passagem nomeados, `mathStudioJson` opcional).
- Coordenadas do espaço de página usam DPI de autoria 150: 1 pt = 150/72 px. Fontes, margens, preenchimento/espessuras de linha de tabela, renderização de fórmulas e exportações compartilham `AndroidText`/`TextMeasurer` para que medição e pintura concordem. Uma fonte de corpo 13 pt renderiza a `13 × 150 / 72 ≈ 27.08` pixels de página.
- Itens de tela estão em coordenadas de mundo/conteúdo; a viewport mapeia pixels de tela para coordenadas de mundo com pan/zoom. Ícones de instância do Math Studio são armazenados como `MathStudioInstanceItem` (48 px lógicos no espaço paginado; inserção infinita escala pelo zoom atual para manter tamanho legível na tela).
- Itens são `CanvasItem`s polimórficos com `GeometrySnapshot`/comandos de desfazer: traços (amostras float empacotadas relativas à origem local), formas, caixas de texto, tabelas de fluxo, tabelas nativas, imagens (apoiadas em arquivo), áudio, notas adesivas, links, campos de marcação, instâncias do Math Studio. Snapshots são referências baratas para salvamento automático e desfazer; snapshots de geometria restauram transformações.
- Uma pintura em pixels é um pacote `.pcanva` normal cujo único item `paint` no nível superior carrega `rect`, `paint_w`, `paint_h`, `angle` opcional e um array `layers` com metadados `{id, name, visible, opacity, blend, asset, w, h}` (mais sinalizadores opcionais `alpha_lock`, `clipped` e `reference`); os pixels de cada camada são um PNG armazenado em `assets/image-NNN.png`, mantendo o mesmo pipeline de ativos das imagens. O esquema v2 registra `w`/`h` para abrir sem sondar cada PNG de camada; arquivos v1 sem esses campos resolvem as dimensões na migração/materialização. Dimensões são limitadas a 8192 e camadas a 64, e referências de ativos são validadas ao carregar. `CanvasCodec.looksLikePaint` detecta esse pacote de pintura única pelo manifesto (lendo apenas essa entrada em canais buscáveis) para abri-lo no editor de pintura. O motor de pintura abre com pré-visualizações rápidas de 1024 px refinadas em segundo plano sob um orçamento fixo de memória de pré-visualização, carrega blocos de 512 px sob demanda em decodificações de faixas por linha ao ampliar/editar (desenho progressivo de blocos sobre a pré-visualização com prioridade de requisições para a camada ativa), atualiza apenas os retângulos sujos da pré-visualização durante traços ao vivo e salva mesclando os blocos editados sobre o PNG de origem intacto.
- Camadas de tinta vivem em um `LayerStack` compartilhado em `Document` e `InfiniteDocument`: lista de `Layer(id, name, visible, locked)` por documento mais `active`, com `CanvasItem.layer` nomeando a camada de cada item. Os itens permanecem em uma lista plana em ordem z agrupada pela ordem das camadas (imagens de papel no nível -1, fita/áudio sem camada acima de pilhas com várias camadas), preservando caches e comandos existentes; edições de camada usam `EditLayers`, `SetItemLayer` e comandos compostos de ordem com desfazer/refazer completo.
- Comandos de histórico cobrem edições, páginas, estilos, transformações, inserções, omissões, prévias de tabela/estilo, camadas e rajadas de texto. Desfazer/refazer restaura índices/identidade de forma consistente com seleção e caches de busca.

## Pacotes de nota e tela

`.pnote` e `.pcanva` são contêineres ZIP. Todo manifesto é versionado (`format`, `version`, `writer`); o esquema atual é a versão 3, e `BundleMigrations` atualiza notas/telas v1/v2 de forma transparente na leitura, rejeitando versões futuras desconhecidas em vez de interpretá-las errado. Arquivos buscáveis são lidos saltando pelo diretório central do ZIP até o manifesto e os ativos armazenados (transferências de canal sem cópia); pipes e pastas criptografadas usam o caminho sequencial com buffer.

- `manifest.json` (JSON deflated) armazena metadados do documento, páginas/itens ou itens de tela, conteúdo de fluxo, estilos, links, flags de permissão/criptografia, JSON do Math Studio (`math_studio`), fundo/pontos de passagem da tela, etc. Chaves opcionais `layers` / `active_layer` e `layer` por item são escritas apenas quando o documento deixa a camada única padrão, mantendo arquivos padrão idênticos byte a byte para leitores antigos.
- `assets/` armazena cargas binárias referenciadas por entradas do manifesto: imagens, PDFs de origem embutidos, áudio, gravações e dados semelhantes. Ativos são armazenados (não deflated) para que mídia inalterada possa ser preservada byte a byte.
- `.xnote`/`.xcanvas` legados continuam legíveis; tipos de item desconhecidos são pulados e campos ausentes caem para padrões.
- O salvamento usa estratégia temporária de codificar/validar/substituir. Gravações paginadas podem remendar apenas a cauda alterada de `manifest.json` preservando ativos armazenados existentes; pequenas reescritas destrutivas mantêm um backup até a substituição validar. Uma origem corrompida/truncada/ilegível é rejeitada antes de sobrescrever. Se um PDF mudou em outro app, um diálogo de conflito pergunta qual versão manter, e colisões de salvamento bifurcam com segurança em vez de perder edições.
- Tipos típicos de item no manifesto incluem `stroke`, `shape`, `text`, `text_box`/flow, `table`, `image`, `audio`, `sticky`, `note_link`, `math_instance`, `markup` e entradas de PDF/anotação. Um item de áudio pode carregar um campo opcional `transcript` (esquema v3): a transcrição concluída no dispositivo fica salva no manifesto da nota/canvas e é reutilizada nas próximas aberturas; **Transcrever novamente** substitui o texto. Links clicáveis (campos `link`/mapas de item) e cartões de link de nota serializam como campos nativos; o `math_json` da instância do Math Studio armazena seu snapshot privado `MathStudioData`.

### Snapshot do Math Studio (`math_studio` / `math_json`)

`MathStudioData` serializa JSON versionado (`"v": 1`) com:

- `tab`: nome do enum `MathTab` selecionado por último (`CALCULATOR`, `SOLVER`, `GRAPH_2D`, `GRAPH_3D`, `FIELDS`, `CALCULUS`, `DATA`, `MATRIX`, `PYTHON`, `SYMBOLIC`, `UNITS`, `CATALOG`).
- `calc`: entrada, resultado, ângulo, `ans` complexo, histórico, variáveis.
- `solver`: input, op, variable, at/from/to/order/y0/method/odeMethod/samples/seed/title/result/detail/latex/insert/error.
- `plot2d`: modo, expressões, curvas paramétricas, lista implícita, expressão complexa, voltas polares, domínio, grade, animação.
- `plot3d`: modo, listas cartesiana/cilíndrica/esférica/paramétrica/implícita, expressão/componente complexa, domínios, grade, resolução, quaternion de órbita/zoom, lock-domain, animação.
- `fields`: modo, listas escalares/vetoriais (2D/3D), intervalos, centro, densidade, grade, nível, configurações de sonda de caminho/superfície, ponto de sonda, paleta, cor por valor, órbita, animação.
- `calc2`: ferramenta de cálculo, entradas (expressão, variável, at, ordem, limites, método, campos ODE, campos root, campos series), título/resultado/detalhe/erro.
- `sym`: expressão, variável, at, ordem, título/resultado/detalhe/latex/erro.
- `units`: categoria/de/para/valor.
- `data`: séries (`name`, color, visible, points/style/errors/fill/tangents/spline/fit/degree/smooth/window, arrays x/y/xerr/yerr limitados a 5.000), escalas/potências/ticks/grade/paleta/título/rótulos/configurações de tangente dos eixos.
- `matrix`: entrada, índice selecionado, modo de fração, entradas (`name`, rows, cols, cells). Resultados de avaliação são recalculados a partir de expressão/células quando necessário.
- `python`: `PythonNotebookState.toJson()` (`v`, `allowBackground`, células com code/kind/exec/stdout/stderr/error/traceback/duration/outputs, variáveis, arquivos de sandbox).

Restaurar campos malformados/desconhecidos cai com segurança para padrões; restaurar nunca inicia Python. O painel selecionado e animação/pedido pendente são aplicados sincronamente antes da primeira composição para que o painel salvo não pisque Calculadora. O `studioJson` da instância do Math Studio viaja no item; uma instância totalmente nova começa de nulo (padrões novos), nunca do snapshot principal da nota.

## Sidecars e índices locais

Dentro da pasta de notas concedida, `.xnote/` contém:

| Caminho | Finalidade |
| --- | --- |
| `colors.json` | Códigos de cor por item |
| `color-names.json` | Nomes do usuário para códigos de cor |
| `pins.json` | Itens fixados |
| `metadata.json` | Resumos/palavras-chave por nota (`{"version":1,"notes":{...}}`; resumo ≤ 4.000 caracteres, ≤ 32 palavras-chave ≤ 64 caracteres cada) |
| `templates/` | Modelos importados/empacotados |
| `note-templates/` | Notas/telas salvas como modelos reutilizáveis |
| `syncignore` | Exclusões de sincronização estilo Gitignore (todos os provedores de sincronização) |
| `trash/` | Lixeira local; excluída da sincronização |

Bancos/caches privados do app (excluídos do backup Android/transferência de dispositivo):

- `llm_rag.db`: blocos SQLite/embeddings determinísticos com hash de 64 dimensões, metadados de notas, resumos de imagem em cache.
- `note_links.db`: cache de grafo de links de notas reconstruível; repopulado quando notas abrem ou o Grafo reexamina.
- `note_keywords.db`: índice invertido normalizado de palavras-chave/nomes do explorador (termos, mapa de trigramas Unicode, listas de postings) reconstruído a partir dos sidecars de metadados de pasta quando necessário.
- `session*/`, `tab-sessions/`, `note_thumbs/`, `pdfsrc*`, `noteimg*`, `savetmp*`, `batchpdf*`, `pdfexport/`, `pdfcommit/`, `port*`, `recordings/`: dados de trabalho temporários/texto puro, imagens espelhadas, cache de página, sessões; sem backup.
- `python_notes/`: config/cache do motor, pacotes Python puros instalados, cópias de trabalho do sandbox por sessão.
- `vaultwork/`: cópias de trabalho descriptografadas para pastas criptografadas desbloqueadas; zeradas/excluídas ao bloquear/fechar.
- `pgp/`: chaves privadas/públicas envolvidas por frase secreta.
- `share/`, `companion_pins.json`, Room DB: identidade TLS do companheiro, pins, concessões, jornais.
- `noBackupFilesDir/sync*/`: registros/logs/tokens de sincronização do provedor; credenciais de nuvem em prefs `SecureBlob`.
- `cacheDir/updates/`: APKs de atualização baixados.
- `latex_ai.xml`: apenas chaves de API de LLM por perfil (definições de perfis LLM e políticas de ferramentas VLM ficam nas preferências comuns em `config/`, sem chaves).
- `math_llm_secure.xml`: apenas a chave de API da matemática manuscrita personalizada, criptografada com AndroidKeyStore AES-256-GCM SecureBlob; URL/modelo/prompt personalizados e o modelo de matemática selecionado ficam em preferências comuns em `config/`, sem chaves.
- `addons/math-ocr/models/<id>/`: arquivos dos modelos de matemática baixados (`texteller`, `pix2text-mfr` ou `pp-formulanet-l`) com seu marcador de versão; excluídos de backup e removíveis em Configurações.
- `addons/speech/whisper-tiny/`: modelo opcional de fala para texto no dispositivo (`encoder_model_quantized.onnx`, `decoder_model_merged_quantized.onnx`, `vocab.json`) com marcador de versão; excluído de backup e removível em Configurações. `cache/dictation/dict-*.pcm` contém apenas PCM temporário de ditado e é excluído imediatamente após conversão/cancelamento/falha/parada do app.
- `note_tabs_workspace.xml`, `companion.xml`, `config/`, `fonts/`, `templates/`, `stamps/`, `theme/`: somente `config/`, diretórios de ativos importados e `zoombar.xml`/`pencilcase.xml` estão na lista de permissões de backup Android.

Veja os arquivos `PRIVACY.md` e `SECURITY.md` do repositório para as tabelas autoritativas de fluxo de dados e backup.

## Pipelines de texto, tabelas, fórmulas e gráficos

- **Layout de fluxo:** `FlowLayout`/`FlowFrame`/`FlowPainter` dispõem parágrafos (estilos, listas, citações/chamadas, código, tabelas, fórmulas inline) em caixas de linha e fragmentos; conteúdos de célula dentro de tabelas de fluxo são parágrafos comuns marcados com posições de célula (`CellIndex`), então cursor/IME/seleção/desfazer funcionam uniformemente. O layout roda fora da thread para telas infinitas com rejeição de revisão; caixas de texto rasterizam em quads de bitmap limitados em níveis de densidade de zoom.
- **Tabelas nativas:** `TableItem` armazena geometria, texto da célula, larguras de coluna/alturas de linha, aparência/estilo e sobrescritas por célula. `TableVisualLook.of(surface, accent)` deriva preenchimentos/separadores opacos; a pintura da célula encolhe o texto até um tamanho mínimo de ajuste e depois renderiza marcas de overflow `#`. Tabelas de fluxo usam `TableStyle` e `TableVisualLook` para superfícies/bordas correspondentes.
- **Renderização matemática:** `MathRendering.formulaBitmap` usa um motor matemático local (`StaticLayout`/bitmap do Android ou renderizador LaTeX dependendo do caminho) para compor fórmulas; o avaliador vive em `com.xnotes.math` (`ExpressionParser`, `Evaluator`, `MatrixCalc`, `Symbolic`, `Units`, etc.) e é Kotlin puro. Fórmulas de chat convertem densidade/largura disponível em tamanho de ponto/escala apropriados.
- **Gráficos de grafo/campo:** exportadores 2D/3D/campos/dados/cálculo desenham em bitmaps com cores de série do tema; snapshots do Math Studio armazenam estado do modelo em vez de bitmaps renderizados; a inserção cria um item de imagem com bytes salvos nos ativos da nota.
- **PDF:** o PDFium renderiza páginas em faixas; anotações são armazenadas como marcações/itens do app. A exportação constrói um PDF real com tinta vetorial (caminhos com pontas arredondadas/grupos translúcidos), texto selecionável, links, marcadores e ativos embutidos; exportações multipágina usam um serviço em primeiro plano e confirmação estagiada. O parsing de links/texto do PDFium é limitado a páginas visíveis/tocadas com coalescência/cache fora da thread.
- **Cache:** camadas paginadas armazenam faixas de largura total em cache sob um orçamento de memória; a evicção recicla superfícies/faixas. A grade espacial da tela infinita indexa limites de pintura para recorte da viewport; caches de geometria/cauda de traço e malhas de texto são reutilizados entre quadros. Refinamento de traço mipmapped/LOD roda depois que o zoom estabiliza. Pressão de memória do desktop/Android reduz caches de bitmap/SVG.

## Busca, RAG e links

- **Busca por palavras-chave/nome no explorador:** termos normalizados + trigramas Unicode + postings em `note_keywords.db`, atualizados incrementalmente a partir dos metadados da pasta; sidecars de conteúdo permanecem autoritativos e os índices são reconstruídos em início a frio/restauração.
- **Busca de texto completo:** `SearchSession` cobre texto da nota, fluxo digitado, anotações, metadados, palavras-chave; busca paginada e infinita compartilham lógica de realce/salto.
- **Grafo de links de notas:** metadados de link armazenados nas notas; `note_links.db` é um cache com auto-reparo ao abrir a nota e ao reexaminar o Grafo. IDs externos de notas validam contra arquivos conhecidos; links obsoletos/renomeações são tratados na atualização do índice.
- **RAG de LLM:** divisão em blocos/embeddings locais como descrito em [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md); notas de cofre excluídas de índices em disco; consultas recuperam top-K blocos mais metadados/seleção/anexos.

## Runtime Python e internos do gerenciador de pacotes

- `ComputeManager` possui um único `PythonRuntime` (Chaquopy), um agendador/fila, sessões (`KernelSessionState`: key, title, sessionId, status, allowBackground, generation, sandboxPath), informações do motor (`PythonEngineInfo`: state, version, implementation, module count, RAM, error) e ganchos de serviço em primeiro plano para células em segundo plano. `register`, `submitCell`, `cancelTasks`, `restartSession`, `shutdownSession`, `shutdownAll`, `startEngine` coordenam execução e selos da UI.
- `xnotes_kernel.py` cria `_SESSIONS[session_id]` com dicionário de namespace, contador de execução, diretório de trabalho e lista de última saída. `execute(session_id, code, sandbox_path)` restaura caminhos de config/cache/pacotes, redireciona stdout/stderr, executa código compilado no namespace da sessão, captura a expressão final e converte valores em saídas: `text`, `latex` (SymPy), `markdown` (Rich/Markdown), `table` (Polars/DataFrame/NumPy/list/dict/tuple com limites), `image` (figuras Matplotlib salvas em PNG, imagens Pillow), `error`, mais resumos de variáveis. Limites máximos de saída: 60.000 caracteres de texto, 50 linhas de tabela, 32 colunas, 16 saídas, 80 variáveis.
- Chamadas de arquivo do código do usuário passam por wrappers guardados (`open`, `os`, verificações de caminho) enquanto as funções originais permanecem disponíveis internamente; o cancelamento injeta `KeyboardInterrupt` na thread de execução via `ctypes`; a redução de heap chama `malloc_trim` da libc onde disponível.
- `PythonPackageManager` usa operações serializadas por mutex, listas de permissões, metadados JSON do PyPI (cache de 6 h), verificações de host HTTPS, verificação SHA-256, inspeção/extração de wheel para estagiamento, confirmação transacional, `installed.json` e recarga ao vivo de `sys.path`.
- Ferramentas Python orientadas por modelo chamam o mesmo `ComputeManager` com chave de sessão alvo, caminho de sandbox, espera de 180 segundos e callbacks de colocação de saída; nenhum sandbox separado é criado para ferramentas.

## Arquitetura de sincronização

- Provedores compartilham um planejador de três vias estilo Git (`Syncer`/`Planner`) comparando registros locais, remotos e de último acordo por caminho (`SyncStore`), com visões de hash de conteúdo/tamanho/mtime e resolução explícita de conflito/exclusão. Adaptadores de provedor implementam listagem/upload/download/exclusão/metadados para Drive, Nextcloud/WebDAV, Filen e Dropbox. Registros/logs de sincronização ficam em `noBackupFilesDir/sync*/`.
- `.xnote/syncignore` é estilo Gitignore (âncoras, `*`, `**`, `?`, classes de caracteres, negação, barra final). Alternâncias de não sincronizar editam-no. Sidecars mesclam entrada por entrada onde seguro.
- Pastas criptografadas formato 2 são marcador opaco `.xnotes-vault` + arquivos `xf.*` / diretórios `xd.*`; a sincronização move bytes e tokens de sufixo sem chaves, incluindo enquanto bloqueada, e exclusões evitam nomes em texto puro na Lixeira. Cofres formato 1 retêm nomes em texto puro; conteúdos ainda criptografados.
- Sincronização ao vivo do companheiro (`ShareServer`/`CompanionService`/Room) usa TLS mútuo, certificados autoassinados RSA-2048 fixados por impressão digital SHA-256, pareamento de 6 dígitos, operações JSON em quadros com sequência/batimento/backoff, concessões por arquivo e aprovação para criação/exclusão, jornais de versão autoritativos pelo host, commits temp+rename e `resync` de versão obsoleta. Veja `docs/share-sync.md` para o núcleo legado de snapshot HTTP e detalhes de protocolo.
- O Cast local roda um servidor HTTP/MJPEG simples separado vinculado ao endereço LAN enquanto habilitado; veja [Sincronização, segurança, backups e atualizações](sync-security.md).

## Build, release e fronteiras de segurança

- **Verificação offline:** `./gradlew :app:testDebugUnitTest :app:assembleRelease --offline --console=plain` reutiliza caches do Gradle/pip; testes na JVM do host cobrem cripto/sincronização/matemática/LLM/validação de modelo e pacote Python/parsers/lógica de UI.
- **Assinatura/release:** a assinatura de release lê `keystore.properties` não rastreado; builds oficiais vêm somente do fluxo de release do GitHub Actions (cadeia de ferramentas fixada em Docker, compilação Kotlin no processo, testes, montagem de release, verificação `apksigner`) em tags `v*` ou mudanças na linha principal de `app/build.gradle.kts` para atualizações somente de versionCode. A impressão digital SHA-256 do certificado e regras de assinatura estão no `SECURITY.md` do repositório.
- **Verificação de atualização:** `api.github.com/repos/ResendeGHF/polars-notes/releases/latest`; compara versionName numérico e depois versionCode anunciado (`Version code: <N>`), baixa o primeiro `.apk` limitado a 300 MiB, valida pacote/versionCode e invoca o instalador de pacotes Android via `FileProvider`. O Android impõe continuidade de assinante.
- **Cripto do cofre:** Argon2id (memória/iterações/lanes limitadas) envolve uma chave de dados de 256 bits em magic de cabeçalho `XNV1` com AAD vinculada à versão; arquivos usam AES-256-GCM (`XNE1`, nonce aleatório de 96 bits, AAD `xnotes-vault-file-v1`). Nomes formato 2 usam AES-256-GCM-SIV determinístico por chave de diretório derivada por HMAC-SHA256(chave de dados, dirId de 128 bits), saída base32, dirId em AAD; tokens de sufixo de conflito preservam nomes base. Segredos/dados de trabalho são excluídos de backups; a zeragem é por melhor esforço em runtimes/flash gerenciados.
- **Fronteira de ameaça VLM/LLM:** descrita em [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md) e no `SECURITY.md` do repositório; código proposto pelo modelo não é confiável e passa por barreira por ferramenta, e Python executa no processo com o sandbox Android do app mais guarda de caminhos (não uma fronteira de contenção do SO).

## Mapa do repositório (alto nível)

| Caminho | Conteúdo |
| --- | --- |
| `app/src/main/java/com/xnotes/canvas/` | Estado de tela/entrada/renderização paginado, tinta ao vivo, seleção, inserir espaço/omitir, interações de tabela |
| `app/src/main/java/com/xnotes/core/` | Modelos, geometria, histórico, matemática de traço/forma, motor de fluxo, motores de PDF/texto/chat/sincronização/abas, formato de nome de cofre |
| `app/src/main/java/com/xnotes/crypto/` | Criptografia de cofre/nomes, manuseio de chaves/mensagens OpenPGP |
| `app/src/main/java/com/xnotes/python/` | Ponte de runtime, ComputeManager, gerenciador de pacotes, armazenamento de sandbox, modelo de notebook, serviço em primeiro plano |
| `app/src/main/java/com/xnotes/share/` | Identidade TLS, API ShareServer, protocolo do companheiro, Room grants/devices |
| `app/src/main/java/com/xnotes/platform/` | Clientes Android de OCR/LLM, pontes PDFium/tree-sitter, serviços de sincronização, atualizações, auxiliares de importação/compartilhamento |
| `app/src/main/java/com/xnotes/ui/` | UI Compose, editor, explorador, Math Studio, chat LLM, tabelas, configurações, wiki, tutorial |
| `app/src/main/python/` | `xnotes_kernel.py`, `polars.py`, `manim.py`, `manim_physics.py` |
| `app/src/main/assets/wiki/` | Wiki Markdown localizado (`en`, `pt-BR`, `zh-Hans`, fallback em inglês) |
| `app/src/main/assets/scm/`, `fonts/`, `licenses/`, `templates/` | Gramáticas, fontes, textos de licença, modelos empacotados |
| `app/src/main/cpp/` | PDFium embutido, tree-sitter, gramáticas, JNI/CMake |
| `docs/` | Notas de design de protocolo, fluxo de texto, benchmark nativo e compartilhamento/sincronização |
| `REUSE.toml`, `LICENSES/` | Metadados REUSE e textos de licença canônicos |
