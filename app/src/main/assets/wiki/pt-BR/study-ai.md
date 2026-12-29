# Estudo, OCR, manuscrito e IA

Todos os recursos desta página são opcionais e só rodam quando você os invoca. O processamento de OCR/ML é local; recursos de IA contatam apenas o provedor/endpoint que você configurar. Chaves de API ficam em armazenamento privado e nunca são incluídas em backups de configurações. Para o chatbot completo, o catálogo seguro de ferramentas do Math Studio e a referência de políticas VLM, veja [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md). Para detalhes do runtime Python, veja [Python Notebook](python-notebook.md).

## Reconhecimento de manuscrito (Converter em texto)

- **Motor:** o ML Kit Digital Ink Recognition processa os traços selecionados diretamente (tinta vetorial → `Ink` do ML Kit), totalmente no dispositivo depois que o modelo de idioma é baixado.
- **Idioma:** escolha o idioma BCP-47 em **Configurações → OCR** (padrão `pt-BR`; os idiomas oferecidos incluem `pt-BR`, `pt`, `cs`, `sk`, `en`, `de`, `fr`, `es`, `it`, `nl`, `pl`, `da`, `sv`, `fi`, `hu`, `ro`, `el`, `tr`, `ru`, `uk`, `ja`, `ko`, filtrados aos que o ML Kit suporta). O modelo baixa no primeiro uso ou pelo controle Baixar; modelos baixados podem ser excluídos.
- **Uso:** selecione o manuscrito com Selecionar/Laço e escolha **Converter em texto** na barra de seleção/ações. O texto reconhecido se torna texto editável (ou preenche o contexto de texto/célula alvo). Corrija quaisquer erros normalmente.
- **Células de tabela:** o reconhecimento de células de tabela usa o mesmo idioma/modelo configurado em modo texto simples com prioridade numérica e frações normalizadas para `a/b`; veja [Tabelas e dados](tables-and-data.md).
- **Privacidade/compromissos:** traços são processados localmente pelo SDK do ML Kit; downloads de modelos/diagnósticos podem contatar o Google nos termos do ML Kit (divulgado em `PRIVACY.md`/`SECURITY.md`). A qualidade do reconhecimento depende do modelo, idioma, capricho da caligrafia e agrupamento de traços.

## Manuscrito para matemática

- **Escolha do reconhecedor:** **Configurações → OCR → Matemática manuscrita** oferece **TexTeller 3.0** (padrão), **pix2text-mfr 1.5**, **PP-FormulaNet-L 1.0** e **API de LLM personalizada**. A escolha é salva como preferência; definições de modelo/URLs/modelo/prompt são preferências comuns e não contêm chave.
- **Modelos no dispositivo:** modelos ONNX convertidos baixados somente quando você escolhe Baixar para o modelo selecionado, das versões fixas do GitHub `NeDDy3z/Sponka-Math-Models`:
  - **TexTeller 3.0** — padrão; encoder-decoder ViT em tons de cinza 448×448, 3 arquivos (`encoder_model.onnx`, `decoder_model.onnx`, `tokenizer.json`, 318.241.812 bytes no total), Apache-2.0, upstream `OleehyO/TexTeller`.
  - **pix2text-mfr 1.5** — encoder-decoder RGB 384×384, 3 arquivos (119.650.191 bytes no total), MIT, upstream `breezedeus/Pix2Text`.
  - **PP-FormulaNet-L 1.0** — modelo ponta a ponta em tons de cinza 768×768, 2 arquivos (`model.onnx`, `tokenizer.json`, 370.140.165 bytes no total), Apache-2.0, upstream `PaddlePaddle/PaddleOCR`.
  - Cada arquivo é fixado por tamanho exato e SHA-256 e verificado antes do uso; downloads têm retomada. Os arquivos instalados ficam em `addons/math-ocr/models/<id>/` privado do app (excluído de backup/backups de configurações e removido só quando você exclui o modelo). O ONNX Runtime vem no APK; a inferência funciona offline após o download. Arquivos antigos do modelo único pix2text são migrados para a pasta dele.
- **API de LLM personalizada (opcional, fora do dispositivo):** escolha qualquer endpoint de chat completions compatível com OpenAI, modelo, prompt opcional e chave de API (opcional na maioria dos servidores auto-hospedados). Toque em **Testar** para enviar uma fórmula de exemplo gerada. Chaves de API são armazenadas criptografadas com AndroidKeyStore AES-256-GCM (`SecureBlob` em `math_llm_secure.xml`) e excluídas de backups; URL/modelo/prompt ficam em preferências comuns. Quando esta opção está selecionada e você invoca a conversão, o Polars renderiza os traços selecionados como PNG e envia essa imagem, prompt, nome do modelo e chave de API diretamente ao endpoint configurado (sem relay Polars). Um endereço `http://` fora da rede local não é criptografado e mostra aviso. Use somente onde o provedor pode ver a caligrafia.
- **O que os reconhecedores tratam:** frações empilhadas, integrais, somas/produtos, raízes, derivadas, expressões com múltiplas variáveis, símbolos gregos, matrizes/vetores quando reconhecidos e matemática manuscrita em geral; a saída é LaTeX que pode ser inserido/editado.
- **Fallback:** se o modelo selecionado no dispositivo não estiver instalado (ou URL/modelo da API personalizada estiver vazio), um reconhecedor estrutural embutido trata fórmulas básicas.
- **Instalar/remover:** **Configurações → OCR → Matemática manuscrita** (seletor, Baixar/Excluir/Tentar novamente, descrição/licença/tamanho/RAM/site do modelo ou campos da API personalizada). Remover um modelo restaura o fallback; os arquivos baixados nunca saem do dispositivo após o download, a menos que você escolha a API de LLM personalizada.
- **Encaminhamento de resultados:** equações reconhecidas podem ser inseridas em notas ou enviadas para destinos do Math Studio (Solver/Simbólico/2D/3D/Laboratório de dados/Matriz dependendo do conteúdo). As mesmas regras de colocação são descritas em [Math Studio e Calculadora](math-studio.md).
- **Limitações e privacidade:** traços muito pequenos, símbolos sobrescritos, layouts de várias colunas ou notação incomum podem ser mal reconhecidos; use o editor de fórmulas/teclado matemático para corrigir. A ressalva de telemetria embutida do ONNX Runtime (a telemetria é desativada na inicialização, mas o provedor continua incluído) está documentada em `PRIVACY.md`/`SECURITY.md`; downloads de modelos contatam GitHub Releases, e a opção de LLM personalizado contata o endpoint configurado.

## Fala para texto (ditado e transcrições de áudio)

- **Motor e localidade:** o **Whisper Tiny** opcional roda totalmente no dispositivo pelo ONNX Runtime incluído no APK. O codificador/decodificador ONNX quantizados e o vocabulário são baixados somente quando você toca em Baixar (cerca de 42 MB, três arquivos) de uma revisão fixa do Hugging Face de `Xenova/whisper-tiny`, com verificação de tamanho exato e SHA-256; depois de instalado funciona offline. Áudio, gravações e texto das transcrições nunca são enviados ao Hugging Face, à OpenAI, ao projeto Polars ou a terceiros. A telemetria do ONNX Runtime é desativada na inicialização (`OrtEnvironment.setTelemetry(false)`), embora o provedor continue incluído no APK.
- **Ditado em campos de texto:** toque no microfone da barra de formatação de texto (fluxo Markdown de notas paginadas e caixas de texto ricas), na barra de estilo de caixa de texto/rótulo aberta no canvas/nota, ou ao lado do campo de prompt do chat LLM. A gravação usa PCM mono de 16 kHz em um único arquivo temporário privado em `cache/dictation/`; toque no microfone/Parar para concluir ou em Cancelar na faixa flutuante de ditado. O arquivo temporário é excluído imediatamente após a conversão local, cancelamento, falha ou parada do app, e sobras são apagadas na próxima abertura. O texto simples reconhecido é inserido no campo ativo com espaçamento adequado; o idioma é detectado automaticamente.
- **Record audio e transcrição:** o recurso existente **Record audio** para gravações de aula não muda: gravações concluídas permanecem para sempre na nota junto aos seus ativos, mantêm a codificação `.m4a`, os controles de forma de onda/reprodução e a sincronização de tinta por tempo, e nunca são modificadas nem excluídas pela transcrição. Arquivos de áudio anexados também são preservados. Selecione uma pílula de áudio e escolha **Transcrever** no menu/ações de seleção, ou use o botão de transcrição no painel do player.
- **Painel flutuante de transcrição:** o painel **Transcrição** arrastável/redimensionável flutua como o chat LLM e guarda tamanho/posição próprios. Mostra o progresso no dispositivo e depois renderiza a transcrição como Markdown (WebView sem scripts e sem rede). Ações: **Copiar transcrição**, **Colocar no canvas como Markdown** e **Transcrever novamente**. Em nota paginada, Colocar acrescenta texto rico Markdown nativo em novas páginas, criando quantas páginas forem necessárias para toda a transcrição; no canvas infinito coloca um item de texto rico Markdown nativo no centro da visualização. A colocação é desfazível. A transcrição concluída é salva no item de áudio no manifesto da nota/canvas (além de um cache de sessão), então reabrir o painel mostra o texto imediatamente sem o modelo; o áudio preservado pode ser transcrito de novo a qualquer momento. Gravações longas são divididas em blocos com corte de silêncio, checagens de fala/confiança, compressão e filtro de blocos duplicados para reduzir alucinações do Whisper Tiny, com progresso percentual exibido durante a transcrição.
- **Instalar/remover:** **Configurações → OCR → Fala para texto** baixa, tenta novamente, cancela ou exclui o modelo opcional com progresso e tamanho; um diálogo de download também aparece ao usar ditado/transcrição sem o modelo. Excluir o modelo não afeta notas, gravações ou textos de transcrição já colocados no canvas.

## Escrita para código

Células do Python Notebook suportam **manuscrito para código** pela ação da célula: desenhe código com stylus/dedo no bloco de prática e o ML Kit o converte em Python editável inserido no cursor da célula. Revise/corrija indentação e símbolos antes de executar; use o editor de código normal para correções.

## Perfis de IA e provedores

- **Perfis nomeados:** **Configurações → OCR → Modelos de IA**. Adicione/edite/exclua perfis com provedor, modelo, URL base opcional e chave de API. Provedores compatíveis: **Gemini**, **OpenAI** (compatível com OpenAI), **Claude (Anthropic)** e endpoints **Personalizado** compatíveis com OpenAI (Ollama, LM Studio, llama.cpp, auto-hospedados).
- **Padrões de papel:** **Padrão leve** (tarefas rápidas/de fundo: resumos, extração de texto de imagens, nomeação de chat por IA, LLM para Resumo, papel de fundo) e **Padrão de raciocínio** (manuscrito para LaTeX/Markdown, padrão do chatbot). **Modelo para tarefas de fundo** escolhe a preferência Leve ou Raciocínio para trabalhos em segundo plano com fallback para o outro perfil utilizável.
- **IDs de modelo embutidos:** padrões atuais GA/amigáveis à camada gratuita Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`; IDs salvos aposentados/de cota pesada migram ao carregar, IDs personalizados preservados.
- **Armazenamento de chaves:** chaves de API de perfis LLM são armazenadas por perfil em SharedPreferences privadas do app (`latex_ai.xml`), nunca em JSON de perfil nas exportações `config/`, backups de configurações ou backup/transferência de dispositivo Android. Excluir um perfil remove sua chave. A chave separada da API de matemática manuscrita personalizada é armazenada criptografada via AndroidKeyStore AES-256-GCM (`SecureBlob`, `math_llm_secure.xml`), também excluída de backups; limpar o campo da chave a remove.
- **Detalhes do protocolo do provedor:** Gemini `x-goog-api-key`; OpenAI `/v1/chat/completions` com `max_completion_tokens` e esforço de raciocínio (pensamento baixo/desativado para modelos que pensam por padrão); Anthropic `/v1/messages` com URLs normalizadas por versão e blocos de raciocínio preservados entre rodadas de ferramentas; endpoints personalizados usam chat-completions da OpenAI. Respostas com erro/vazias/truncadas exibem erros legíveis em vez de brancos silenciosos. Uma imagem por requisição para tarefas leves de visão, limitada pelas configurações de borda máxima/detalhe. Veja [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md) para detalhes completos de chat/ferramentas.

## Visão geral do chatbot

- Painel de chat flutuante, arrastável/redimensionável, com vários chats nomeados por documento mantidos pela sessão do app, respostas/nomeação em segundo plano entre trocas de aba, nomes iniciais automáticos, renomear, **Nomear com IA**, excluir e respostas no mesmo idioma.
- Especificações de anexo de página (`1-10`, `1,3,5`, vazio, página atual como padrão), até 10.000 páginas; mais de 5 páginas enviadas como um único PDF em vez de muitas imagens. Em telas, páginas são substituídas pela seleção/contexto ativo.
- Renderização rica de Markdown/LaTeX/código; blocos de código têm rótulo de linguagem, cores de sintaxe, botão de copiar, rolagem horizontal/vertical limitada para que não cubram o texto; equações se ajustam ao texto do corpo e à largura disponível.
- **Opções de economia de tokens** em Configurações → OCR: recuperação RAG (tamanho do bloco, top-K, embutir ao salvar), metadados de nota preguiçosos + `read_note`, envio somente da seleção ativa, janela de chat literal + resumo contínuo, extração de imagem uma vez + texto/descrição em cache, remoção de imagens antigas do histórico, borda máxima de imagem, miniaturas de baixo detalhe, cache de prompt, papel de fundo, aparo de formatação, tokens máximos de saída, tamanho do painel de chat.
- **Ferramentas seguras do Math Studio:** 39 ferramentas controladas por Permitir/Perguntar/Negar por ferramenta em **Configurações → Políticas VLM**; o padrão Perguntar mostra argumentos e código Python; o trabalho de LLM usa por padrão uma nova instância nomeada do Math Studio salva com a nota. Catálogo completo e fluxos: [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md).

## LLM para Resumo

- Usa o modelo **Padrão leve**. Amostra no máximo **quatro páginas representativas** (ambas as páginas de abertura para detalhes de capa/título/curso/instrutor, uma do meio e a última em obras mais longas) renderizadas com uma borda limitada de **768 px**, diretamente numa única requisição em vez de percorrer/renderizar o livro inteiro.
- O prompt pede texto de resumo simples (máx. 600 caracteres) e até 12 palavras-chave, extrai nomes visíveis de professor/instrutor/leitor/autor com funções e tópicos específicos de livro/aula, nunca inventa nomes; a saída é normalizada/limitada e escrita no idioma da interface do app independentemente do idioma da nota (nomes próprios/matemática preservados).
- O resultado abre no editor de metadados compartilhado para revisão antes de salvar em `.xnote/metadata.json`; acione pela barra de seleção/menu excedente do explorador. Exige um modelo Leve/padrão com capacidade de visão configurado; falhas mostram um erro.

## Converter manuscrito para LaTeX

- No menu excedente do explorador de uma nota (somente notas paginadas): renderiza a nota inteira em PDF temporário, rasteriza cada página (borda longa até 1600 px) e pede ao modelo de visão **Padrão de raciocínio** configurado para transcrever texto LaTeX simples.
- Regras do prompt: desenhos/gráficos/rabiscos/riscos ignorados; corpo do texto simples; matemática inline `$...$`; matemática de exibição `\[...\]`; somente LaTeX básico; nunca inventar conteúdo ilegível.
- Sanitização da saída: remove cercas de código, preâmbulo/documentclass/usepackage ecoados, invólucros não article; reescreve `\text{...}` como `\mathrm{...}`; monta um documento nu `\documentclass{article}` com `\newpage` entre páginas não vazias.
- Salvo pelo seletor de criar documento do Android como `<name>.tex` com progresso/cancelamento. Exige um modelo de Raciocínio configurado; respeita as regras de idioma da requisição/idioma do app.

## Converter manuscrito para Markdown

- Mesmo pipeline de PDF/visão de nota inteira e modelo Padrão de raciocínio (somente notas paginadas).
- O prompt pede títulos, listas e tabelas Markdown onde o layout mostrar claramente, com matemática inline `$...$` e de exibição `\[...\]`; desenhos ignorados; sem preâmbulo LaTeX.
- O sanitizador remove cercas de código, pula páginas vazias, une páginas com marcadores invisíveis `<!-- Page N -->`. Salvo como `<name>.md` via seletor de criar documento com progresso/cancelamento.

## Digitalizar traço em traços

Converte uma foto, imagem digitalizada ou PDF de papel manuscrito/impresso em uma nova `.pnote` editável de traços reais sensíveis à pressão, descartando o fundo digitalizado.

- **Origem e geometria:** imagem ou PDF multipágina; seletor de página; prévia de bordas preto no branco ao vivo; margens de corte; rotação de quarto de volta; rotação fina de ±15°.
- **Filtros:** brilho/contraste; limite automático/Sauvola local ou manual; realce automático; inversão claro-no-escuro; limpeza de manchas/ruído; remoção de linhas pautadas/mobiliário; modo de conteúdo manuscrito vs texto impresso.
- **Saída:** predefinições de cor de tinta (5), largura da tinta, nome da nota; cada página traçada vira uma página da nota dimensionada à proporção de origem; pressão a partir do raio do traço, pontos de ponto único preservados, nenhum fundo restante.
- **Receitas multipágina:** configurações personalizadas por página ou uma receita aplicada a todas as páginas.
- **Ajuste com IA:** pede ao modelo de visão de fundo configurado parâmetros de traço por página, mostra a foto ao lado das bordas atuais; a resposta é normalizada para uma receita explícita de limite manual/sem realce automático e aplicada como receita personalizada da página. Erros de provedor/formato aparecem inline; nenhum arquivo de nota é modificado a menos que você aplique/salve.
- **Traçar da câmera:** capture foto → arraste os quatro cantos para desentortar → filtrar/clarear/contraste/inverter/realçar → salvar como nota de digitalização filtrada ou entregar a Digitalizar traço em traços.

## Texto para manuscrito

- Abra em **Inserir → Texto para manuscrito** em notas paginadas. Entradas: texto digitado, caixa de texto selecionada, arquivo `.txt`/Markdown/LaTeX importado ou PDF (até 100 páginas).
- Markdown/LaTeX preservam títulos, listas, matemática inline/exibição (como matemática editável), tabelas (como tabelas editáveis) e blocos de código; o corpo do texto se torna formas de glifos vetoriais sólidos a partir do contorno da fonte de manuscrito fluindo para páginas novas acrescentadas.
- Escolha tamanho da letra 12–32 pt; opcionalmente substitua a caixa de texto selecionada; toda a conversão é uma edição única desfazível.
- PDFs: páginas com camada de texto são estruturadas em objetos de manuscrito/matemática/tabela; páginas somente de imagem são traçadas em traços de caneta; páginas ilegíveis são reportadas.

## Digitalizar páginas

- Digitalização de documentos multipágina em **Inserir → Digitalizar páginas** ou toque longo: captura por câmera/galeria, corte de quatro cantos auto-detectado ou arrastável com lupa, filtros Original/Cinza/Tinta/Realçado, brilho/contraste, rotação de quarto de volta, reordenar/excluir, prévia ao vivo, inserção em notas paginadas ou telas em cascata a partir do ponto alvo.
- Veja [Início, arquivos, importações e exportações](home-and-files.md) e [Notas, desenho e páginas](notes-and-drawing.md) para o comportamento de inserção.

## Comportamento e segurança de requisições de IA

- Requisições vão diretamente do dispositivo ao provedor selecionado; sem relay Polars. HTTPS é o normal; um endpoint `http://` personalizado fornecido pelo usuário não é criptografado.
- Dados enviados dependem do recurso: prompts, histórico/resumo de chat, texto/blocos/metadados da nota selecionada, imagens/PDFs de páginas renderizadas, texto de anexos, cabeçalho de autenticação da chave de API, metadados padrão da requisição; com ferramentas, nomes/argumentos/resultados de ferramentas incluindo prévias de saída Python aprovadas.
- Caches/índices locais (`llm_rag.db`, embeddings de RAG, resumos de OCR de imagens) são privados do app e excluídos do backup. Notas em cofre criptografado são excluídas de RAG/índices.
- Ações do Math Studio propostas pelo modelo passam pela barreira de políticas VLM por ferramenta (padrão Perguntar). Negar/fechar bloqueia a execução; Python aprovado executa localmente sob a guarda de caminhos do runtime Python (não uma prisão do SO) — só aprove código em que confia.
- **Solução de problemas:** nenhum modelo configurado → adicione perfil em Configurações → OCR; erros/cota do provedor → verifique chave/modelo/URL base e tente outro perfil; resposta vazia → tente de novo ou aumente tokens de saída; ferramentas não suportadas → endpoint mais antigo/personalizado pode rejeitar esquemas de ferramentas e o cliente cai para respostas sem ferramentas; imagens ignoradas → o modelo pode não suportar visão ou restrições de borda máxima; Ajuste com IA/conversão LaTeX/Markdown exige perfil com visão e orçamento de tokens de saída suficiente; notas enormes podem atingir limites — divida páginas/notas.

## Páginas relacionadas

- [Chat LLM e ferramentas VLM do Math Studio](llm-and-vlm-tools.md)
- [Python Notebook](python-notebook.md)
- [Math Studio e Calculadora](math-studio.md)
- [Tabelas e dados](tables-and-data.md)
- [Referência de Configurações](preferences.md)
- [Sincronização, segurança, backups e atualizações](sync-security.md)
