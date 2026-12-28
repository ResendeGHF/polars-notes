# Referência de Configurações

Alterações em Configurações aplicam-se imediatamente e salvam automaticamente. Use o campo de busca no topo para achar qualquer ajuste por nome ou descrição; categorias são listadas quando **Dividir configurações em categorias** está ligado (Dispositivo → Desenho) e a página pode ser mostrada como uma lista única quando desligado. Cada página de categoria termina com **Redefinir esta página** (Segurança e Dispositivo colocam controles de redefinição de forma ligeiramente diferente); Dispositivo também tem **Redefinir tudo**. Redefinições mudam apenas preferências, nunca notas.

## Aparência

- **Ícone do app:** escolha entre ícones integrados do launcher: **Clássico** (urso em polígono) mais variantes de átomo **Azul**, **Verde**, **Inverso**, **Laranja**, **Rosa**, **Roxo**, **Vermelho**, **Sólido** e **Amarelo**. Cada um troca um alias real de atividade no manifesto para o ícone da gaveta de apps. A importação de ícones personalizados do launcher não é oferecida intencionalmente pelo mecanismo do launcher Android; pacotes de ícones de origem em `assets/icons/` são convertidos em tempo de build.
- **Tema:** Sistema (seguir SO), Escuro, Claro ou Preto OLED (padrão Escuro na configuração salva deste fork; OLED usa superfícies realmente pretas). Tema claro usa superfícies brancas neutras/seleções preenchidas com cor de destaque.
- **Cores do sistema / Cores:** use cores Material do papel de parede no Android 12+, ou escolha Personalizado: semente de destaque e semente de superfície opcional, mais **Estilo Material** (Suave/Tonal Spot, Vívido/Vibrant, Original/Fidelity, Divertido/Expressive, Fresco/Fruit Salad, Limpo/Rainbow, Discreto/Neutral, Escala de cinza/Monochrome). O seletor de superfície pode ficar acinzentado/desativado para superfícies de tom único/derivadas do destaque.
- **Contraste:** contraste Material de reduzido (-1) a padrão (0) até alto (1).
- **Forma / Cantos:** estilo global de cantos Reto, Arredondado ou Suave; painéis individuais podem expor uma escada de cantos (Reto/Arredondado/Suave ou 0–48) quando aplicável.
- **Vidro líquido:** ative o chrome de vidro experimental (blur no Android 12+; refração AGSL no Android 13+) com um controle deslizante de **Intensidade** (0–100, padrão 50). Aplica-se a barras de ferramentas flutuantes/fixas, menus na janela, painel lateral e chrome flutuante; Início/tela permanecem sólidos. Mudar tema/vidro pode invalidar capturas de fundo.
- **Decoração da janela** / opção de ocultar decoração de janela onde exposta afeta o tratamento de decoração das barras do sistema.

## Barra de ferramentas

- **Estilo:** Fixa ou Flutuante; **Posição** Superior, Inferior, Esquerda, Direita; **Tamanho** Compacto, Regular ou Confortável. Pressionar/arrastar uma borda da barra também pode reposicioná-la.
- **Prévia/espaços de trabalho:** a página mostra a prévia da barra atual do Polars Notes ou Canvas. **Configurar barras de ferramentas** abre um estúdio de dois painéis com prévia escalável do dispositivo, abas Barra / Tamanho e posição / Elementos, categorias de ferramentas pesquisáveis com descrições, seções/faixas por arrastar e soltar, espaços de trabalho Polars salvos, modelos prontos e controles de mostrar/ocultar para formas/conectores. Seções podem se distribuir continuamente ou por regiões Início/Centro/Fim.
- **Elementos configurados** incluem Início/título/barra lateral/abas, família de canetas (Caneta, Tracejada, Caligrafia, Velocidade, Afunilada, Marca-texto, Caneta unificada), Borracha, Mover, Selecionar, Forma, Texto, Caixa de texto, Tabela, Fita, Inserir/Imagem, Math Studio, Leitor, Marcação, Régua, Captura de tela, Varinha mágica, Desfazer/Refazer, navegação de página/busca/chat, Estilos/Margens/Visualizar/Configurações/Zoom/Ajustar/Bloquear zoom/Tela cheia, Cores, Estojo, Inserir espaço/Omitir, menu Visualizar, Pontos de passagem/Minigmapa da tela, divisores/espaçadores e chat.
- **Configurar barras de seleção e de abas:** toque em ações para mostrar/ocultar e pressione-arraste entre a barra de seleção flutuante e seu menu de 3 pontos, ou reordene ferramentas da barra de abas em cada lado. A barra de abas pode ter Início/voltar (`<`) e Painel lateral à esquerda; Configurações, Ajustes, Cast, temporizadores e Hora com Bateria à direita. Instalações novas incluem Início, Painel lateral, Ajustes, Cast e Hora+Bateria; Configurações/temporizadores podem ser adicionados com o menu **+**.
- **Amostras de cor / formas:** escolha a quantidade de cores da barra e oculte formas/conectores não usados dos seletores. **Barras divididas:** compartilhe uma barra dividida entre notas/telas ou mantenha layouts separados; escolha estilo compartilhado/misto para cada interface.
- **Estojo / barra de zoom:** alternâncias de exibição ficam em Configurações/notas onde expostas; larguras predefinidas do estojo podem ser anotadas como nenhuma/ponto/número.

## Caneta e stylus

- **Botões laterais 1 e 2:** atribua o que segurar cada botão da caneta ativa (Borracha, Mover, Selecionar, Nenhum) e o que um clique executa (Desfazer, Refazer, alternâncias, Página anterior, Ajustes da ferramenta, Ocultar abas, Debug, Nenhum). Canetas específicas de dispositivo (Samsung S Pen, OnePlus Stylo, Xiaomi Focus Pen Pro, Redmi Smart Pen, Positivo Vision Pen, HONOR Magic-Pencil 4s, Huawei M-Pencil 3, Lenovo Tab Pen Plus) mapeiam seus botões/teclas reportados para essas ações.
- **Hover:** permita que o botão atribuído de Borracha/Mover funcione ao flutuar em canetas suportadas.
- **Toque duplo:** mapeie o toque duplo no corpo da stylus (canetas sem botões laterais) para uma ação de toque.
- **Formas e rotação:** **Encaixar traços mantidos em formas** (padrão ligado; parar no fim do traço encaixa em linha/retângulo/círculo/elipse/polígono/polilinha/curva suave/gráfico de função) e **Encaixar rotação** com **Passo** 1°, 15°, 30°, 45°, 90° ou 180° (padrão 1°/ligado; também editável no modal Selecionar/Laço).
- **Calibração da stylus:** calibração guiada com mira mede o deslocamento X/Y; **Deslocamento da stylus X/Y** manual em dp ajusta finamente a paralaxe (limitado ao máximo do calibrador). Opção de redefinir restaura deslocamentos zero.
- **Popups de caneta:** ajustes por ferramenta para espessura, sensibilidade à pressão, estabilização (Força/Cruzamento), opacidade, brilho, encaixe, afinamento/suavização/velocidade máxima da caneta de velocidade, multiplicador de caligrafia, ponta afunilada, traço/espaço, pontas/intensidade/fundo/faixa de expansão do marca-texto.
- **Popup da borracha:** modos traço/área/laço, filtros de tipo de item, crescer com velocidade, escala, alternar de volta, apagar rabisco, apagar marcação, tamanho.

## Toque e teclas

- **Desenhar com o dedo (padrão desligado):** desligado significa que um dedo move e dois dedos dão zoom/pinça; ligado permite que a ponta do dedo desenhe. Stylus sempre desenha.
- **Momento de rolagem (padrão ligado):** um toque rápido desliza depois que o dedo levanta.
- **Mover com zoom bloqueado:** movimentação com um dedo, dois dedos ou nenhuma enquanto o zoom está bloqueado.
- **Toques multi-dedo:** mapeie toques limpos de dois, três e quatro dedos para ações (Desfazer, Refazer, alternâncias, Página anterior, ajustes da ferramenta, Ocultar abas, Debug, Nenhum; quatro dedos padrão Debug).
- **Rejeição de palma** e comportamento de dedo/borracha conforme exposto; **Teclas de volume viram páginas** (padrão desligado).
- **Opções de bloqueio de zoom/gesto da tela** e comportamento da pílula de zoom com dois dedos.

## Notas

- **Iniciar em tela cheia** (automático/padrão ou explícito), **Abrir arquivos em abas**, **Manter tela ligada**.
- **Margem da página/lateral** em px (padrão 16, faixa 0–80; 0 ajusta de borda a borda) e **Ocultar bordas da página**.
- **Limites de zoom:** habilite zoom mínimo/máximo percentual para notas (mín. 20%–1600%, padrão mín. 50%, máx. 400%) e mín./máx. de zoom separados para telas (padrão 2%–6400%, limites 1%–100000%).
- **Velocidade de rolagem automática** (menu Visualizar; padrão 20 décimos de mm/s, faixa 1–100; rolagem automática desligada até iniciar).
- **Desempenho:** orçamento de **Memória de cache** de página (Automático ou passos manuais de MiB; automático = 12 telas limitado a 1/16 da RAM, piso 64 MiB; manual até mín(1/4 da RAM, 1024 MiB)), orçamento de **Memória de abas** (Automático = baseado no heap; manual em MiB; LRU descarrega abas menos usadas recentemente e reabre do arquivo) e **Desativar buffer frontal** (apenas para tremulação/lentidão de tinta; envia tinta pelo caminho comum da tela). **Resolução máxima de cache** (1024–4096 px, padrão 2048) limita a resolução do cache de página.

## Novas notas

- **Modelo de nome de arquivo:** tokens de data/hora `YYYY`, `MM`, `DD`, `HH`, `mm`, `ss` e `#` para o próximo número livre, com prévia ao vivo e predefinições.
- **Tamanho/orientação padrão da página** (tamanhos nomeados ou Largura/altura personalizada em milímetros, precisão de exibição de 0,01 mm; limites personalizados impostos) e **cor da página** (seguir tema ou explícita).
- **Modelo/estampa padrão da página** e **Inverter cores por padrão** (desligado por padrão; aplica-se apenas a novas notas/telas, nunca a arquivos existentes).
- Os padrões aplicam-se apenas a notas/telas recém-criadas; documentos existentes mantêm seus próprios estilos.

## Texto e código

- **Atalhos Markdown** (títulos `#`, listas, `**negrito**`, etc.), **Detectar equações** (`$...$`, `$$...$$`, `\(...\)`, `\[...\]`), **Comandos de barra** no início da palavra, **Traduzir títulos de chamadas** (desligado mantém Nota/Dica/Importante/Aviso/Cuidado em inglês).
- **Idioma de código padrão** para Colar como código e alternância de código (padrão `cpp`; `plain` desativa realce), e **Tema de código Helix importado** (`.toml`; importar/redefinir para cores integradas).
- **Fontes:** importe arquivos `.ttf`/`.otf` para seletores de fonte (armazenados em `filesDir/fonts`, incluídos em backups de configurações); remova fontes personalizadas. Famílias empacotadas mais tokens genéricos Sans/Serif/Mono/Hand estão disponíveis; fontes importadas podem ser pré-visualizadas em sua própria face. A lista de fontes inclui Fira Code/Sans, IBM Plex Mono, Inter, JetBrains Mono, Lato, Lora, Montserrat, Nunito, Open Sans, Playfair Display, Poppins, Raleway, Roboto/Mono, Source Code Pro/Sans 3, Ubuntu/Mono, etc.

## Início e arquivos

- **Início abre em:** pasta superior, última pasta usada ou prateleiras (Recentes e Fixados sob a pasta de notas).
- **Layout padrão do explorador** (Lista/Grade/Galeria/Coluna/Linha do tempo) e **layouts do alternador** (pelo menos um deve permanecer ligado; ordem segue a ordem enum/configurada).
- **Seções da barra lateral:** mostrar/ocultar Recentes, Modelos, Fixados, Cores, Arquivos, Sincronização, Lixeira (somente quando a retenção mantém a Lixeira), Sobre; Sincronização/Arquivos/Sobre podem ser ocultados independentemente.
- **Exibição do explorador:** memória de visualização por pasta; contagens de pasta; extensões de arquivo; arquivos/pastas ocultos com ponto; estilo de data relativo/dia/data; toque abre vs pré-visualiza; pré-visualização fácil ao toque; ordenação de pastas com reconhecimento numérico natural.
- **Nomes de cores:** abra a página Nomes de cores para atribuir ou limpar nomes para códigos de paleta (armazenados em `.xnote/color-names.json`).
- **Retenção da Lixeira:** 0 = excluir imediatamente; 7/30 dias; `TRASH_FOREVER` até esvaziar manualmente.
- **Importações:** **Importar PDFs como** Perguntar / PDF / Nota; **Importar arquivos `.sdocx` automaticamente** (desligado por padrão; varredura recursiva converte e exclui a origem somente após gravação bem-sucedida da nota; notas existentes com mesmo radical pulam a origem). Opções relacionadas ao Leitor/digitalizador e **Marcadores de título do PDF** na exportação.
- Nomes de cores/metadados/fixados ficam nos sidecars da pasta de notas; dados locais da pasta viajam com a sincronização da pasta.

## Sincronização

- **Serviço de nuvem:** Google Drive (padrão), Nextcloud, Filen, Dropbox ou WebDAV. Selecionar um serviço muda o provedor ativo; credenciais/registros de cada provedor ficam em disco até desconexão explícita.
- **Conta:** conectar/entrar/desconectar para o serviço selecionado; o Drive mostra a nota da pasta `Polars`; outros provedores mostram o próprio nome do serviço/planilha de login; erros de configuração como cliente OAuth do Drive ausente ou login falho são mostrados inline.
- **Neste dispositivo:** **Downloads de sincronização** — ao abrir ou automaticamente (automático também dispara uma verificação quando selecionado); **Intervalo de sincronização** 1, 3, 5, 15, 30 minutos ou 0 = somente manual (padrão 3); interruptor **Somente Wi-Fi** (padrão desligado).
- **Status/página Sincronização:** o link abre a tela completa de Sincronização com Alterações, Precisa de você, Sincronizado, Somente na nuvem, Não sincronizado, Recente, configurações, ações push/pull/fetch/sincronizar, prompts de conflito, log e opções específicas do provedor. Veja [Sincronização, segurança, backups e atualizações](sync-security.md).

## OCR, manuscrito, modelos de IA e otimizações de LLM

- **Idioma de reconhecimento de manuscrito:** tag BCP-47 (padrão `pt-BR`), limitado a idiomas do ML Kit; usado por Converter em texto, OCR de células de tabela e manuscrito para código. Baixe/exclua modelos de idioma com feedback de progresso/tamanho; o primeiro uso baixa automaticamente.
- **Matemática manuscrita (OCR de matemática):** escolha **TexTeller 3.0** (padrão), **pix2text-mfr 1.5**, **PP-FormulaNet-L 1.0** ou **API de LLM personalizada**. Para modelos no dispositivo o cartão mostra descrição, dados de treinamento, licença, tamanho, orientação de RAM/velocidade e site de origem, além de Baixar/Tentar novamente/Cancelar/Excluir com progresso e retomada por HTTP Range; cada modelo baixa seus arquivos ONNX/tokenizer fixados e verificados por SHA-256 somente quando escolhido das versões GitHub `Sponka-Math-Models` e funciona offline. O fallback estrutural funciona sem um modelo instalado/configurado. A API de LLM personalizada mostra URL da API, chave de API opcional (armazenada criptografada em `math_llm_secure.xml` via AndroidKeyStore, nunca em backups de configurações), modelo, prompt opcional (com Redefinir prompt), botão **Testar** que envia uma fórmula de exemplo gerada, aviso de HTTP sem criptografia para URLs `http://` não locais e uma nota de privacidade explicando que a imagem da caligrafia é enviada a esse servidor quando invocada.
- **Fala para texto (ditado e transcrições):** modelo opcional Whisper Tiny no dispositivo (~42 MB, três arquivos fixos do Hugging Face). Mostra progresso/tentar novamente/cancelar, status baixado com confirmação de exclusão e a nota de licença; nada baixa até você tocar em Baixar. Funciona offline depois de instalado e fornece os botões de microfone nos campos de texto/chat e o painel flutuante de transcrição para gravações armazenadas. O arquivo PCM temporário do ditado é excluído imediatamente após a conversão.
- **Modelos de IA (perfis de LLM):** liste perfis salvos; **Adicionar modelo** abre o editor de perfil com nome, provedor (Gemini, OpenAI, Claude, Personalizado), ID do modelo, URL base opcional, chave de API (armazenada separadamente); perfis existentes podem ser editados/excluídos (excluir remove a chave).
- **Padrões de papel:** seletores Padrão leve e Padrão de raciocínio (ambos escolhem entre perfis salvos; fallback para o primeiro perfil se obsoleto). Papel de fundo (Leve/Raciocínio) fica em Otimizações de LLM.
- **Otimizações de LLM:**
  - **Usar recuperação RAG** (padrão ligado), **Tamanho do bloco RAG** (200–4000, padrão 800), **Principais blocos** (1–10, padrão 4), **Embutir notas ao salvar** (padrão ligado).
  - **Ferramentas de nota preguiçosas** (padrão ligado): metadados mais ferramenta `read_note`.
  - **Enviar apenas a seleção ativa** (padrão ligado).
  - Janela de **Histórico de chat literal** (2–20, padrão 6), **Resumo contínuo** (padrão ligado).
  - **Extrair imagens para texto uma vez** (padrão ligado), **Remover imagens do histórico de chat** (padrão ligado), **Borda máxima da imagem** (256–2048 px, padrão 1024), **Miniaturas de imagem de baixo detalhe** (padrão desligado).
  - **Cache de prompt** (padrão ligado), **Modelo para tarefas de fundo** Leve/Raciocínio (padrão Leve), **Aparar excesso de formatação** (padrão ligado), **Tokens máximos de saída** (128–8192, padrão 4096).
  - **Fração de largura do painel de chat** (0,28–1,0, padrão 0,42) e **fração de altura** (0,35–1,0, padrão 0,76) mais posição X/Y persistida; o painel também pode ser arrastado/redimensionado diretamente.
- **Endpoints Ollama/personalizados:** URL base em branco usa o padrão do provedor; endpoints personalizados devem expor chat completions compatíveis com OpenAI; endpoints `http://` simples são permitidos para servidores locais, mas não protegidos por TLS.

## Políticas VLM

Uma página dedicada (`PrefCategory.VLM_POLICIES`) agrupa toda ferramenta de `MathStudioCatalog` por painel (Calculadora, Solver, Gráfico 2D, Gráfico 3D, Campos, Cálculo, Simbólico, Unidades, Laboratório de dados, Matriz, Python, Catálogo, Math Studio) com uma escolha **Permitir / Perguntar / Negar** por ferramenta:

- **Permitir:** executar sem confirmação.
- **Perguntar (padrão):** pausa a chamada de ferramenta do modelo (até 180 s) e mostra o diálogo de aprovação com painel/nome/título/descrição da ferramenta, JSON de argumentos e — quando presente — código Python num bloco de código separado, colorido por sintaxe e copiável; Permitir/Negar.
- **Negar:** bloqueia a execução e retorna erro `denied: true` ao modelo.
- O cartão **Sobre estas políticas** explica o modelo. Escolhas salvas ficam nas preferências comuns do app (`Preferences.vlmToolPolicies`, em `config/`, sem chaves secretas), sobrevivem a reinícios/backup de configurações/lista de backup Android e mesclam com os padrões (ausente = Perguntar). **Redefinir esta página** redefine todas as escolhas de política para Perguntar.
- Use Perguntar/Negar para ações Python/de escrita em notas que você não quer autônomas. Verificações de política ocorrem antes de cada ferramenta, incluindo instâncias nomeadas do Math Studio criadas automaticamente. Veja [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md) para a lista de ferramentas.

## Segurança

- **Pastas criptografadas:** crie em Início `+` → **Nova pasta criptografada**; informe nome/senha/confirmação (≥8 caracteres, sem recuperação), memória/iterações/lanes do Argon2 ou predefinições Rápido/Padrão/Forte. Cofres começam bloqueados; bloquear zera chave/arquivos de trabalho. Formato 2 criptografa nomes e conteúdos; formato 1 legado legível.
- **Chaves OpenPGP:** liste chaves; **Nova chave** (nome, email, frase secreta ≥8 caracteres) gera Ed25519 + Curve25519/X25519; importe chaves públicas/privadas; exporte chave pública; exporte chave privada envolvida para backup; exclua chaves. Chaves privadas armazenadas envolvidas por frase secreta em `filesDir/pgp/`.
- **Troca de nota criptografada:** **Exportar criptografada** no menu ⋮ da nota assina com sua chave e criptografa para uma chave pública destinatária; **Importar nota criptografada** em Início `+` abre arquivos `.pgp`; original/outras notas permanecem inalterados.
- **Portar notas antigas:** procura formatos antigos de formas de fork, grava backups verificados, reescreve para as formas atuais, pula arquivos abertos e verifica cada gravação.
- **Opções de bloqueio do app/biometria** conforme disponíveis no dispositivo usam autenticação Android; segredos permanecem privados do app.

## Dispositivo

- Controle deslizante **Memória de cache**: Automático ou passos manuais de MiB (máximo dependente do dispositivo, piso 64 MiB); a descrição mostra o que Automático calcula neste dispositivo. Controle deslizante **Memória de abas**: Automático (derivado do heap) ou manual; explicação de descarregamento/reabertura de abas LRU. Escolhas de **Resolução de cache de página**: 1024, 1536, 2048, 2560, 3072, 4096 px.
- **Desenho:** **Desativar buffer frontal** (fallback de tinta para tremulação/lentidão); **Dividir configurações em categorias** (liga/desliga lista de categorias vs lista de página única).
- **Backup:** **Exportar configurações** / **Importar configurações** — ZIP portátil de toda preferência, barras de ferramentas, canetas, tema, gestos, padrões de notas, visualizações do explorador, opções de sincronização, perfis de IA sem chaves, opções de desempenho, fontes, modelos, adesivos, tema de código. Notas, URI da pasta de notas, fixados, recentes, estado de janela e segredos (chaves de API, credenciais de nuvem, chaves privadas PGP, pareamento do companheiro) são excluídos. A importação mescla/aplica ao vivo e valida caminhos.
- **Redefinir:** **Redefinir esta página** redefine apenas memória/backbuffer/prefsCategories/backup do Dispositivo? (Dispositivo redefine memória/buffer frontal/dividir categorias); **Redefinir tudo** retorna toda preferência aos padrões, remove preferências temporárias/de sessão? (mantém notas, fontes importadas/tema de código, arquivos pessoais).
- **Controles de Debug/gravação** conforme expostos (por exemplo, HUD de debug alternado via mapeamento de gesto/toque de quatro dedos, auxiliares de gravações/notificações); gravações/caches temporários são privados do app e excluídos do backup.
- **Controles de versão/atualização do app** ficam em Sobre: interruptor Atualizações automáticas, Verificar atualizações, Instalar atualização quando pronta, notas de versão/status, links do projeto, licenças.

## Observações práticas

- **Busca** corresponde a nomes e descrições de ajustes; resultados de busca abrem o ajuste diretamente, então você não precisa lembrar a categoria.
- **Backups vs sincronização:** backups de configurações são arquivos ZIP manuais apenas para preferências/ativos; sincronização de notas é mecanismo separado. Preferências alteradas por importação de configurações entram em vigor ao vivo, incluindo cadência de sincronização/abas/configuração de página/tema e seleção de provedor do `SyncEngine`.
- **Redefinição:** redefinições de categoria reconstroem apenas os campos daquela categoria a partir dos padrões de fábrica; outras categorias permanecem como definidas. Redefinir tudo não toca notas, cofres ou caches privados de notas do app.
- **Padrões neste build** podem diferir de documentos antigos após migrações; `Preferences.fromJson` cai para padrões seguros em campos malformados, limita valores numéricos fora da faixa e migra chaves legadas (sementes de material única/dupla, IDs de modelo aposentados, campos legados de aba/caneta).
