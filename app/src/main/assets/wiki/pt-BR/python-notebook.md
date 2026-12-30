# Python Notebook, Gerenciador de Computação e pacotes

O Python Notebook é um ambiente Python científico opcional e sob demanda dentro do Polars. Ele roda localmente via Chaquopy (CPython 3.10 para `arm64-v8a`), com uma sessão lógica isolada por nota ou instância do Math Studio. Nada é executado em servidor e nenhum código Python inicia até você iniciar explicitamente o motor ou uma ferramenta VLM aprovada solicitar a execução.

## Arquitetura em resumo

- **Runtime:** uma VM Python do Chaquopy por processo do app. `app/src/main/python/xnotes_kernel.py` implementa `_SESSIONS`, namespaces/contadores de execução/diretórios de trabalho por sessão, wrappers de sandbox de caminho, renderização de saída rica, cancelamento via `KeyboardInterrupt` e recarga de caminho de pacotes. `ComputeManager` e `PythonRuntime` serializam a execução por meio de um agendador central para que apenas uma célula rode por vez, mantendo namespaces isolados.
- **Pilha científica empacotada (somente leitura, offline):**
  - NumPy 1.23.3
  - SciPy 1.8.1
  - SymPy 1.12.1
  - Matplotlib 3.6.0 (Agg sem interface, gráficos exportados como imagens inline)
  - Pillow 11.0.0
  - Módulo de compatibilidade `polars` (`app/src/main/python/polars.py`) implementando `DataFrame`/`Series`, expressões, agrupamento, joins, E/S CSV/JSON e a mesma renderização de cartão de resultado (`import polars as pl`). O Polars nativo não tem wheel Android, então este módulo em Python puro é empacotado.
  - Módulo de compatibilidade `manim` (`app/src/main/python/manim.py`, empacotado como `manim` `xnotes-manim-compat-1`) implementando mobjects/formas comuns do Manim, `Text`/`MathTex`, eixos/gráficos, `ValueTracker`, animações (`Create`, `Write`, `FadeIn`, `FadeOut`, `Transform`, `ReplacementTransform`, `.animate`, grupos/lag/succession) e `Scene` renderizando PNG + GIF animado no sandbox com Matplotlib/Pillow; o Manim nativo (Cairo/Pango/ModernGL/Skia) não tem wheel Android, então esta camada em Python puro é empacotada e instalada por padrão.
  - Módulo de compatibilidade `manim_physics` (`app/src/main/python/manim_physics.py`, empacotado como `manim-physics` `xnotes-manim-physics-compat-1`) implementando APIs comuns de `manim_physics` — `Charge`, `ElectricField`, `Wire`, `MagneticField`, `Lens`, `Ray`/`snell`/`antisnell`/`intersection`, `RadialWave`/`LinearWave`/`StandingWave`, `Pendulum`/`MultiPendulum` e simulação de corpos rígidos `Space`/`SpaceScene` — sem pymunk, shapely ou extensões nativas; instalado por padrão.
  - Pacote de compatibilidade `qiskit` (`app/src/main/python/qiskit/`, empacotado como `qiskit` `1.3.0`) e simulador statevector `qiskit_aer` (`app/src/main/python/qiskit_aer/`, empacotado como `qiskit-aer` `0.15.0`), instalados por padrão e offline: QuantumCircuit/registradores/parâmetros, conjunto padrão de portas, Statevector/Operator/DensityMatrix, AerSimulator/Aer/BasicAer/execute/transpile, subconjunto OpenQASM 2, QFT/RealAmplitudes/EfficientSU2, primitivas Sampler/Estimator, Counts/Result e auxiliares de gráfico Matplotlib. Os wheels nativos/Rust oficiais de Qiskit/Qiskit Aer não têm build Android, então esta camada em Python puro é empacotada somente leitura.
- **Importações preguiçosas:** o kernel não importa NumPy/SciPy/SymPy/Matplotlib/Pillow na inicialização; uma célula paga o custo de importação apenas quando os importa. `DeprecationWarning`s ruidosos de terceiros (por exemplo, Matplotlib 3.6 com pyparsing 3.x) são filtrados para manter o stderr limpo.
- **Sessões:** a chave de sessão de uma nota é `note:<uri-or-doc-id>`; a de uma instância é `instance:<uri-or-unsaved>:<workspaceKey>`. Cada sessão tem seu próprio namespace, contador `In [n]`, fila e diretório de sandbox em `filesDir/python_notes/<sha256-prefix>/sandbox`. Variáveis/namespaces nunca vazam entre notas ou instâncias.
- **Inativo por design:** abrir o painel Python registra a sessão da nota e restaura arquivos do sandbox, mas **não inicia o Python**. O selo do motor mostra o estado desligado até você pressionar **Iniciar motor** (ou uma ferramenta Python aprovada de LLM/VLM executar uma célula). Isso evita custo de inicialização/RAM ao apenas navegar pelo Math Studio.
- **Política de rede:** as células podem acessar a internet pública por uma guarda estrita somente-HTTPS (TCP porta 443, IPv4/IPv6 públicos, TLS verificado). Loopback, redes privadas/LAN, link-local, CGNAT, multicast, reservados, transição/escopo IPv6, HTTP simples, outras portas, UDP/raw, sockets de escuta e conexões diretas por hostname são bloqueados. Downloads vão apenas para o sandbox da sessão, sob os limites normais do snapshot.

## Abertura e ciclo de vida do motor

1. Abra o **Math Studio** (botão `ƒ` da barra de ferramentas) e mude para a aba **Python**, ou toque numa instância do Math Studio configurada/aberta em Python.
2. Em revisão, o painel Python mostra o cartão do motor (estado/versão/RAM/módulos), arquivos do sandbox, barra de ferramentas do notebook, células, inspetor de variáveis e acesso a Pacotes.
3. Pressione **Iniciar motor** no cartão do motor. O Chaquopy inicializa o Python, configura `MPLCONFIGDIR`/`XDG_CACHE_HOME`/`MPLBACKEND=Agg` e adiciona o diretório de pacotes privado do app a `sys.path`.
4. Execute células individuais com o botão Executar da célula/Enter/Shift+Enter (conforme a UI), **Executar tudo** ou **Reiniciar e executar tudo**. **Interromper** cancela células na fila/em execução; **Reiniciar** limpa o namespace/estado importado; **Encerrar sessão** encerra a sessão desta nota (mantendo arquivos/células); **Ligar motor / Parar motor** encerra todas as sessões, descarrega módulos empacotados/gerenciados, reduz o heap, para trabalho em primeiro plano/polling e zera métricas para que um motor ocioso não faça trabalho em segundo plano.
5. O selo/ferramenta **Gerenciador de Computação** (ferramenta de bandeja configurável) mostra estado do motor, contagens de tarefas em execução/na fila, versão do Python/número de módulos e RSS ao vivo; seu popover (tablets) ou painel inferior (celulares) oferece um interruptor mestre de desligamento, opção de recuperação automática de kernel ocioso em 15 minutos e linhas por sessão com status, **Permitir execução em segundo plano**, iniciar/despertar, parar/cancelar tarefa, reiniciar/limpar memória e controles de encerrar sessão.
6. **Execução em segundo plano:** quando habilitada para uma sessão, execuções em segundo plano autorizadas mostram uma notificação de serviço em primeiro plano contínua cuja ação exata é **Parar**. O motor não executa tarefas arbitrárias em segundo plano enquanto desligado.

## Interface do notebook

### Células

- **Células de código** contêm código Python com realce de sintaxe, prompt `In [n]:`, controle executar/parar, adicionar acima/abaixo, mover para cima/baixo, duplicar, limpar saída, conversão Markdown/código, **manuscrito para código** (tinta de stylus/dedo reconhecida em código) e ações de excluir.
- **Células Markdown** renderizam títulos, listas, citações, código cercado, negrito/itálico/código inline e links com alternância prévia/edição; células markdown não executam.
- **Execução:** células rodam via `ComputeManager.submitCell`; o kernel retorna um `KernelResult` com stdout/stderr, erro/traceback, duração, lista de saídas e resumos de variáveis. A expressão final de uma célula é exibida automaticamente (`Out [n]:`), enquanto `display(obj)` emite múltiplas saídas ricas.
- **Saídas:** cartões ricos renderizam texto, LaTeX, Markdown, tabelas, imagens, erros, stdout, stderr, traceback e duração. Pré-visualizações são limitadas (`_MAX_OUTPUTS = 16` no kernel, prévia de tabela até 50 linhas/32 colunas por padrão; a UI limita ainda mais a exibição), enquanto os resumos registram total de linhas/dimensões. Você pode copiar saídas ou **Colocar** na nota/tela ativa (veja abaixo).
- **Estado:** `python.variables` mantém resumos limitados (até 80) mostrados no inspetor; `allowBackground` é por sessão; `execCount` só incrementa na execução; erros mantêm variáveis anteriores intactas, a menos que o código as tenha alterado; o cancelamento marca a célula como cancelada e mantém a sessão utilizável.
- **Magias de linha:** magias leves tratadas pelo kernel: `%pwd`, `%ls`, `%who`, `%whos`, `%reset`, `%matplotlib`, `%version`, `%pip` (auxiliares limitados amigáveis ao notebook; `Packages` é a UI completa de gerenciamento de pacotes).

### Notebooks Jupyter (`.ipynb`)

- A barra de ferramentas do notebook tem as ações **Importar .ipynb** e **Exportar .ipynb**. Ambas trabalham apenas no estado do notebook e nunca iniciam o motor Python.
- **Importar .ipynb** abre o seletor de documentos do sistema (aceita JSON, `application/x-ipynb+json` ou provedores que informam `.ipynb` como binário genérico), lê no máximo 16 MiB, valida nbformat 4 e substitui as células atuais somente depois que o arquivo é analisado com sucesso. Células de código e Markdown mantêm o código-fonte, contadores de execução, stdout/stderr, erros/tracebacks e saídas ricas em cache; células brutas (`raw`) são preservadas como Markdown. Os IDs das células são validados e deduplicados, e a última célula importada vira a ativa. A importação limpa os resumos de variáveis em cache e, se o kernel desta nota já estiver iniciado e ocioso, reinicia seu namespace para que o código importado não veja variáveis antigas; os arquivos do sandbox são mantidos. Um arquivo malformado, legado (nbformat 3), grande demais ou acima dos limites deixa o notebook atual intacto e mostra uma mensagem de erro.
- **Exportar .ipynb** serializa o notebook atual como JSON válido nbformat 4.5, com metadados `kernelspec`/`language_info`, linhas de código-fonte, `execution_count`, saídas de stream, erros (nome/valor/traceback) e saídas ricas `execute_result`/`display_data`. `text/plain` vira texto, `text/latex` vira cartão LaTeX, `text/markdown` vira cartão Markdown, `image/*` em base64 vira imagem e tabelas usam o fallback padrão `text/plain` mais `metadata.xnotes` com columns/rows/totalRows para que uma ida e volta Polars/Math Studio mantenha a tabela nativa. A exportação usa o título da nota (sanitizado) como nome sugerido do `.ipynb` e mostra um aviso de confirmação ou erro.
- **Limites da importação:** somente nbformat 4, no máximo 500 células, 64 saídas por célula, 2.000.000 caracteres por campo de texto e metadados de tabela limitados; nada é executado e o arquivo exportado não incorpora arquivos do sandbox nem variáveis. Como arquivos `.ipynb` podem conter código arbitrário, revise o código importado antes de pressionar **Iniciar motor** ou **Executar tudo**.

### Arquivos do Sandbox

- A barra de chips **Arquivos do Sandbox** lista arquivos no sandbox da sessão. **Importar arquivos** abre o seletor do sistema para CSV, TXT, JSON, PNG/JPG/JPEG/WEBP/BMP/GIF (até 8 MiB por arquivo), copia os bytes para o sandbox e os armazena como metadados `SandboxFile` no snapshot da nota.
- Use caminhos relativos nas células (`open("data.csv")`, `pl.read_csv("data.csv")`, `df.write_csv("out.csv")`, `plt.savefig("plot.png")`). Caminhos absolutos locais do sandbox também funcionam porque bibliotecas Java/científicas podem canonicalizar ou exigir caminhos absolutos; caminhos fora do sandbox da sessão e travessia de diretório pai (`..`) geram `PermissionError` da guarda de caminhos do kernel.
- Após cada célula, o host varre o sandbox incrementalmente (primeiro metadados; só arquivos alterados são relidos) e espelha os arquivos no snapshot da nota. Limites da varredura: 32 arquivos, 8 MiB por arquivo varrido, 32 MiB no total; arquivos extras/grandes demais são ignorados em vez de inchar a nota.
- Arquivos escritos por células persistem com a nota e são restaurados em outro dispositivo/abertura sem iniciar o Python. Excluir um arquivo do sandbox o remove na próxima varredura; remover uma nota remove seu snapshot.

## Acesso à internet pelas células

Células Python têm acesso de saída à internet para trabalho legítimo online, como baixar imagens de referência, buscar conjuntos de dados ou chamar APIs HTTPS públicas. Clientes Python padrão funcionam sem permissões extras: `urllib.request`, `http.client`, `socket.create_connection` para TCP 443, além de pacotes opcionais da lista permitida como `requests` ou `httpx` instalados em **Pacotes**.

### Baixar uma imagem online para o sandbox

```python
import urllib.request
from PIL import Image

url = "https://example.com/picture.png"
urllib.request.urlretrieve(url, "picture.png")

img = Image.open("picture.png")
img  # aparece como saída de imagem; salve edições com img.save("copy.jpg")
```

O destino é um caminho relativo do sandbox, então o arquivo aparece em **Arquivos do Sandbox** após a célula, pode ser lido por células seguintes (`open("picture.png", "rb")`) e é espelhado no snapshot da nota sob os limites existentes (32 arquivos, 8 MiB por arquivo varrido, 32 MiB no total). Mantenha os downloads dentro desses limites se quiser que o arquivo viaje dentro da nota salva; arquivos maiores ficam apenas no sandbox de trabalho temporário e são ignorados pelo scanner da nota. Com `requests` instalado, `requests.get(url, timeout=30).content` funciona do mesmo modo; use `stream=True`/gravação em blocos para respostas grandes.

### Política de rede e limites

- **Somente HTTPS:** conexões de saída devem usar TCP porta 443. `http://`, porta 80 e outras portas são rejeitadas com `PermissionError: ... only outbound HTTPS (TCP port 443) connections are allowed ...`. Redirecionamentos de HTTPS para HTTP falham pelo mesmo motivo.
- **Somente internet pública:** os endereços resolvidos devem ser IPv4/IPv6 públicos unicast globais. Loopback (`127.0.0.0/8`, `::1`), redes privadas/LAN, CGNAT, link-local/metadados, multicast, faixas reservadas/documentação, IPv6 site-local/com escopo, IPv4 mapeado privado e prefixos de transição IPv6 (6to4, Teredo, NAT64) são rejeitados. Hostnames que apontam para localhost ou dispositivos da LAN não podem ser contatados por uma célula; use **Arquivos do Sandbox → Importar arquivos** para imagens/dados locais.
- **TLS verificado:** a verificação TLS padrão do Python permanece ativa, e `configure()` aponta `SSL_CERT_FILE`/`REQUESTS_CA_BUNDLE` para o `cacert.pem` empacotado do Chaquopy, para que `urllib`, contextos `ssl` padrão e `requests` verifiquem certificados públicos. `SSLContext.wrap_socket`/`wrap_bio` remendados rejeitam contextos de cliente com verificação de certificado ou hostname desativada, então certificados autoassinados/inválidos falham com `SSLCertVerificationError` ou o contexto sem verificação falha com `PermissionError`.
- **Sem servidores, UDP ou sockets brutos:** apenas sockets TCP de saída são permitidos. `bind`, `listen`, `accept`, `sendto`, `sendmsg`, UDP/datagrama, sockets brutos e conexões/binds externos `AF_UNIX` são bloqueados. Socketpairs `AF_UNIX` locais são permitidos internamente para que clientes asyncio/HTTP assíncronos funcionem. Código que escuta conexões de entrada não é suportado nas células.
- **Resolução de hostnames:** `urllib`, `requests`, `httpx`, `socket.create_connection` e `socket.socket.connect` resolvem hostnames e validam cada endereço antes de conectar; conexões diretas de hostname via `_socket` são rejeitadas. Proxies apontando para localhost ou portas diferentes de 443 são bloqueados; use URLs HTTPS diretas.
- **Downloads ficam no sandbox:** respostas só podem ser gravadas pela guarda de arquivos do sandbox (caminhos relativos ou dentro do sandbox da sessão). Uma célula ainda pode enviar qualquer dado que consiga ler para um destino HTTPS público que escolher, então só execute notebooks confiáveis e revise código Python de LLM/VLM antes de aprovar.

### Colocar saídas em notas/telas

Todo cartão de saída rica tem ações **Colocar** (`onPlaceOutput`), que criam objetos editáveis nativos na página ativa ou tela infinita em vez de capturas de tela:

| Tipo de saída | Colocada como |
| --- | --- |
| `markdown` | Caixa de texto rica (`PythonOutputFormat.markdownItem`) analisada em parágrafos, listas, tabelas, código, fórmulas; tabelas Markdown se tornam tabelas de fluxo nativas. |
| `text` | Caixa/item de texto editável, com tamanho automático/limitado. |
| `latex` | Item de fórmula matemática editável (`placeMathResult`). |
| `table` | Grade nativa `TableItem` para arrays Polars/NumPy/Python, vetores, matrizes/tensores e saídas de tabela. |
| `image` | `ImageItem` redimensionável de imagens Matplotlib/Pillow/sandbox (base64 decodificado e salvo no diretório de imagens da nota/tela). |

A ferramenta VLM pode colocar saídas automaticamente definindo `place_image=true` / `place_tables=true` em `math_python_run_cell` ou `math_python_run_all`. Imagens importadas/geradas ficam com os ativos da nota e estão sujeitas ao tratamento normal de imagem/tamanho.

## Modelo de persistência

- `PythonNotebookState` serializa para o snapshot JSON do Math Studio (`math_studio` para o espaço de trabalho principal da nota ou `math_json` para uma instância do Math Studio):
  - `allowBackground`
  - `cells`: id, kind (`code`/`markdown`), code/source, exec count, stdout/stderr/error/traceback/duration, outputs (type, text, latex, table columns/rows/totalRows, image base64/mime/width/height, source, result flag)
  - `variables`: name/type/shape/preview/module
  - `files`: name/size/mime/base64 data
- Ao restaurar, saídas são renderizadas estaticamente sem iniciar o Python; células em execução nunca ficam marcadas como em andamento; resumos de variáveis e arquivos do sandbox retornam; um destinatário pode reexecutar células com caminhos relativos do sandbox intactos.
- Snapshots do notebook viajam com o arquivo da nota/tela (incluindo cópias, exportações, sincronização e pastas criptografadas). As cópias de trabalho privadas do app em `filesDir/python_notes/` não são incluídas em backup.

## Comportamento do sandbox e limites de segurança

- **Guarda de caminhos:** o kernel remenda pontos de entrada comuns de arquivo do Python (`open`, `io.open`, `os.open`, `listdir`, `scandir`, `chdir`, `mkdir`/`makedirs`, `remove`/`unlink`, `rename`/`replace`, `rmdir`, `stat`/`lstat`, `access`, `symlink`/`link` e auxiliares relacionados), registrando primeiro as implementações reais. Dentro de uma sessão, caminhos relativos resolvem sob o sandbox daquela sessão. Caminhos absolutos são aceitos apenas dentro do sandbox da sessão (ou somente leitura para caminhos confiáveis empacotados/de pacotes/do sistema exigidos por bibliotecas científicas). Travessia para pai, caminhos qualificados por unidade, escapes por symlink e gravações em dados privados do app falham com `PermissionError`.
- **Quadros confiáveis:** chamadas originadas de quadros de bibliotecas científicas reconhecidos (acesso a fontes/cache do Matplotlib, internos de NumPy/SciPy/SymPy/Polars, importlib, importador de ativos do Chaquopy) recebem exceções estreitas apenas para seus próprios caminhos de configuração/cache/extração de pacotes. Quadros do usuário não recebem acesso de escrita ao armazenamento privado do app.
- **Guarda de processos:** `import subprocess` funciona nas células por compatibilidade com bibliotecas que o inspecionam, mas a criação de processos é negada com `PermissionError`: `subprocess.Popen`/`run`/`call`/`check_call`/`check_output`/`getoutput`/`getstatusoutput`, `os` e `posix` `system`/`popen`/`fork`/`forkpty`/`exec*`/`spawn*`/`posix_spawn*`, `_posixsubprocess.fork_exec`, `multiprocessing`, `pty` e eventos de auditoria de processos são bloqueados; imports `ctypes`/`cffi` e de interoperabilidade Python/Java continuam bloqueados. `import posix` e `import _posixsubprocess` diretos são bloqueados nas células do usuário.
- **Guarda de rede:** um audit hook do Python mais wrappers de socket e SSL aplicam a política HTTPS/público unicast/porta 443 para sockets de saída, rejeitam bind/listen/accept/sendto/sendmsg, UDP/raw e conexões AF_UNIX externas, resolvem hostnames antes de conexões numéricas validadas, e rejeitam contextos SSL de cliente com verificação ou checagem de hostname desativadas. A verificação TLS usa o pacote de CAs do Chaquopy quando disponível. Uma célula não consegue alcançar loopback/LAN/metadados nem escutar conexões de entrada por sockets Python; socketpairs `AF_UNIX` continuam apenas como encanamento no processo. Esta é uma barreira em nível Python, não um firewall do SO; interoperabilidade nativa/Java ou código deliberadamente malicioso pode contornar hooks Python, e células permitidas ainda podem enviar dados que conseguem ler para hosts HTTPS públicos.
- **Não é um sandbox do SO:** o CPython roda no mesmo processo com o UID Android do Polars e expõe interoperabilidade Python/Java via Chaquopy. As guardas de caminho, de processo e de rede são barreiras de proteção para APIs normais do notebook, não uma fronteira de contenção contra Python ou código nativo deliberadamente malicioso. Trate código e código proposto por modelo como código local confiável e revise-o no diálogo Perguntar do VLM quando aplicável. Veja [Sincronização, segurança, backups e atualizações](sync-security.md).
- **Limites de recursos:** o timeout de execução de célula única para células disparadas por VLM é de 180 segundos no caminho da ferramenta; execuções da UI são canceláveis com `KeyboardInterrupt`; saídas são limitadas em quantidade/tamanho; prévias de tabela são limitadas; totais da varredura do sandbox são limitados; o motor pode ser parado/desligado para recuperar memória.

## Gerenciador de pacotes (Packages)

O botão **Packages** na barra de ferramentas do notebook abre o gerenciador curado de pacotes Python puros (`PythonPackageManager` / `PythonPackageManagerUi`). Ele nunca executa `pip` e nunca instala wheels arbitrárias da internet.

### UI e fluxo de trabalho

- Pesquise/filtre o catálogo com as abas **Todos**, **Instalados** e **Atualizações**; pacotes empacotados são mostrados como somente leitura; ações de atualizar metadados, instalar, atualizar, desinstalar e "atualizar tudo" estão disponíveis com feedback de ocupado/status/erro.
- Os metadados ficam em cache por 6 horas em `filesDir/python_notes/packages/catalog.json`; **Atualizar** consulta `https://pypi.org/pypi/<name>/json` para cada candidato da lista de permissões.
- A instalação resolve dependências a partir dos metadados da wheel (marcadores de ambiente suportados), mas toda dependência também deve estar na lista de permissões fixa no código. Se um pacote não estiver no catálogo confiável, instalar/atualizar falha com erro explícito.
- A extração estagiada grava num diretório temporário, verifica e confirma transacionalmente sob um mutex; instalar/atualizar/desinstalar atualiza `installed.json` e recarrega o caminho de pacotes do kernel/invalida caches para que módulos recém-instalados importem sem reiniciar o motor. Desinstalar remove arquivos e entradas de registro apenas daquele pacote (e verifica dependentes).

### Verificação e restrições

- **Somente hosts permitidos:** `pypi.org`, `www.pypi.org`, `files.pythonhosted.org`, somente HTTPS, com validação de redirecionamento e host da URL. Metadados JSON limitados a 16 MiB; wheel limitada a 16 MiB; wheel descompactada limitada a 64 MiB; máximo 4.000 entradas; máximo 16 MiB por entrada.
- **Requisitos de wheel:** nome/formato deve ser uma única wheel Python pura `py3-none-any`; digest SHA-256 deve corresponder ao valor publicado nos metadados do PyPI; entradas do arquivo devem ser relativas/sem travessia/sem symlink; rejeitar caminhos absolutos, `..`, extensões nativas (`.so`, `.pyd`, `.dll`, `.dylib`), cargas ELF/Mach-O/PE e entradas perigosas.
- **Isolamento:** pacotes instalados ficam em `filesDir/python_notes/packages/site-packages`, nunca no sandbox da nota ou caminhos do sistema. NumPy/SciPy/SymPy/Matplotlib/Pillow/Polars/Manim/Manim Physics/Qiskit/Qiskit Aer empacotados são somente leitura e não podem ser substituídos/desinstalados. Pacotes de runtime são código de terceiros executado no processo; desinstale qualquer coisa em que você deixou de confiar.

### Catálogo permitido

Entradas empacotadas/somente leitura: `numpy`, `scipy`, `sympy`, `matplotlib`, `pillow` (importa `PIL`), `polars` (compat), `manim` (compat), `manim-physics` (importa `manim_physics`, compat), `qiskit` (compat), `qiskit-aer` (importa `qiskit_aer`, compat).

Pacotes Python puros confiáveis instaláveis incluem atualmente: `requests`, `urllib3`, `certifi`, `charset-normalizer`, `idna`, `httpx`, `httpcore`, `h11`, `anyio`, `sniffio`, `typing-extensions`, `rich`, `pygments`, `markdown-it-py`, `mdurl`, `networkx`, `beautifulsoup4`, `soupsieve`, `python-dateutil`, `tzdata`, `six`, `tabulate`, `openpyxl`, `et-xmlfile`, `pypdf`, `xlsxwriter`, `markdown`, `more-itertools`, `joblib`, `cloudpickle`, `pytest`, `pluggy`, `iniconfig`, `packaging`, `exceptiongroup`, `tomli`, `colorama`; pacotes quânticos `qiskit-algorithms`, `qiskit-dynamics`, `qiskit-qasm3-import`, `openqasm3`, `arraylias`, `multiset`; e pacotes científicos `pint`, `uncertainties`, `control`, `simpy`, `mpmath`, `pyomo`, `plotly`, `narwhals`, `emcee`, `corner`, `dynesty`, `ase`, `periodictable`, `chemparse`, `skyfield`, `sgp4`, `jplephem`, `imageio`, `scikit-fuzzy`, `pygad`, com dependências puras `pyparsing`, `beautifultable`, `wcwidth`, `dill`, `stevedore`, `tqdm`, `attrs`, `sortedcontainers`, `tenacity`, `decorator`, `platformdirs`, `flexcache`, `flexparser`, `pooch`, `threadpoolctl`, `interface-meta`, `autograd`, `opt-einsum`, `setuptools`. A lista do catálogo é fixa no código; atualizações de versão do app podem mudar a lista.

## Exemplos práticos

### Tabela estilo Pandas com Polars empacotado

```python
import polars as pl
df = pl.DataFrame({
    "x": [1, 2, 3, 4],
    "y": [2.0, 4.1, 5.9, 8.2],
})
df.write_csv("data.csv")
df
```

Execute a célula e depois toque em **Colocar** na saída de tabela para criar uma tabela nativa na nota/tela. Use `pl.read_csv("data.csv")` numa célula posterior para recarregar do sandbox.

### Matriz NumPy e gráfico Matplotlib

```python
import numpy as np
import matplotlib.pyplot as plt
A = np.array([[2, 1], [1, 3]])
print("det =", np.linalg.det(A))
x = np.linspace(0, 2 * np.pi, 300)
plt.plot(x, np.sin(x))
plt.title("Sine wave")
```

A saída da matriz/array pode ser colocada como tabela nativa; a figura Matplotlib é capturada em modo sem interface como imagem e pode ser colocada como imagem redimensionável ou inserida automaticamente por uma ferramenta Python VLM aprovada com `place_image=true`.

### Saída simbólica

```python
import sympy as sp
x = sp.symbols("x")
sp.integrate(sp.sin(x)**2, x)
```

Resultados SymPy com LaTeX renderizam num cartão de saída rica e são colocados como fórmula editável.

### Animação Manim (empacotada por padrão)

```python
from manim import *

class Demo(Scene):
    def construct(self):
        square = Square()
        circle = Circle(color=BLUE)
        self.play(Create(square))
        self.play(Transform(square, circle))
        self.wait()

scene = Demo()
scene.render()  # grava PNG + GIF animado em media/videos/Demo/ no sandbox
scene           # mostra a prévia do quadro final no notebook
```

`manim` é empacotado e instalado por padrão (não é um download de Pacotes): a camada de compatibilidade em Python puro cobre mobjects/geometria 2D, texto/MathTex, eixos/gráficos, ValueTracker, animações e APIs de Scene comuns e renderiza pela pilha Matplotlib/Pillow empacotada. Não é o motor nativo Cairo/OpenGL 3D do Manim; arquivos gravados por `Scene.render()` ficam dentro do sandbox da sessão (`media/videos/...`).

### Manim Physics (empacotado por padrão)

```python
from manim import *
from manim_physics import *

class Fields(SpaceScene):
    def construct(self):
        charges = VGroup(Charge(1, LEFT * 2), Charge(-1, RIGHT * 2))
        self.add(charges, ElectricField(*charges))
        p = Pendulum(2)
        self.add(p)
        self.make_rigid_body(*p.bobs)
        p.start_swinging()
        self.wait(2)

scene = Fields()
scene.render()
```

`manim_physics` é empacotado e instalado por padrão como o pacote somente leitura `manim-physics` (`xnotes-manim-physics-compat-1`). O módulo de compatibilidade em Python puro cobre cargas/campos elétricos, fios/campos magnéticos, lentes/raios, ondas radiais/lineares/estacionárias e simulações simples de pêndulo/corpos rígidos com `SpaceScene`. Não é o motor de física upstream com pymunk/shapely, e `import subprocess` nas células funciona apenas por compatibilidade enquanto iniciar processos continua bloqueado.

## Solução de problemas

- **`import subprocess` funciona mas iniciar um processo falha:** isso é intencional. A criação de processos (`subprocess.Popen`/`run`, `os.system`, `fork`, spawn/exec, `multiprocessing`, `pty` etc.) gera `PermissionError: Starting processes is blocked in the notebook sandbox`.
- **O painel Python diz que o motor está desligado:** pressione **Iniciar motor**. Abrir o painel intencionalmente não o inicia; isso não é um erro.
- **`PermissionError: path is outside the notebook sandbox`:** use caminhos relativos (recomendado) ou caminhos dentro do sandbox da sessão; `..` e caminhos privados do app/do sistema são bloqueados. Mova arquivos para dentro via **Arquivos do Sandbox → Importar arquivos** ou escreva-os a partir do código dentro do sandbox.
- **A requisição de rede falha com `PermissionError`:** células só permitem HTTPS de saída na porta 443 para endereços públicos da internet. Use uma URL `https://` (sem `http://`, outras portas, localhost/IPs da LAN ou dispositivos `.local`), não tente fazer bind/listen nem usar UDP/raw, e importe arquivos locais com **Arquivos do Sandbox → Importar arquivos**. Hostnames devem passar por `urllib`, `requests`, `httpx` ou `socket.create_connection`, não por conexões diretas `_socket`.
- **Erro de certificado HTTPS:** a verificação TLS padrão está ativa contra o pacote de CA do Chaquopy. Verifique relógio/rede do dispositivo e use um certificado público válido; mantenha a verificação habilitada e não desative hostname/certificado. Downloads grandes podem existir no sandbox temporário mas serem ignorados no snapshot da nota pelos limites de 8 MiB por arquivo/32 MiB na varredura.
- **A importação falha após instalar um pacote:** confirme que o pacote está no catálogo permitido, que a instalação teve sucesso e que o motor só foi reiniciado se um módulo nativo/quebrado estiver desatualizado; instalações Python puras recarregam `sys.path` ao vivo. Verifique o cartão de erro para dependência ausente ou wheel rejeitada.
- **A instalação de pacote falha na verificação:** apenas wheels `py3-none-any` publicadas no PyPI com SHA-256 correspondente e nome/dependências na lista de permissões são aceitas. Pacotes auto-hospedados/nativos/apenas hospedados são rejeitados intencionalmente por design.
- **O gráfico aparece em branco:** use o backend Agg sem interface do Matplotlib (já é o padrão); chamar `plt.show()` é desnecessário — o kernel captura figuras após a célula. Salve figuras com `plt.savefig("plot.png")` se precisar de um arquivo nomeado no sandbox.
- **Saída grande demais:** prévias/células são limitadas; imprima resumos ou salve tabelas grandes em CSV no sandbox e importe/coloque intervalos menores.
- **Estado do kernel confuso:** **Reiniciar** limpa o namespace sem excluir arquivos/células; **Encerrar sessão** limpa a sessão desta nota; **Ligar motor / Parar motor** para todas as sessões e libera memória. A execução em segundo plano exige o interruptor por sessão e mostra uma notificação Parar.

## Páginas relacionadas

- [Math Studio e Calculadora](math-studio.md) — integração da aba Python, instâncias, passagens Matriz/Dados.
- [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md) — como chamadas de modelo aprovadas executam células Python e colocam saídas, além das ferramentas `math_python_*`.
- [Sincronização, segurança, backups e atualizações](sync-security.md) — fronteiras de ameaça do sandbox Python e do gerenciador de pacotes.
- [Tabelas e dados](tables-and-data.md) — como saídas de tabela se tornam tabelas nativas.
