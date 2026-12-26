# Estudo, OCR, manuscrito e IA

Toda ferramenta desta página é opcional e só funciona quando você a invoca. Chaves de API ficam num cofre privado e nunca entram nos backups de configurações.

## Reconhecimento de manuscrito (Converter em texto)

- O **ML Kit Digital Ink** reconhece manuscrito selecionado em texto editável, totalmente no dispositivo.
- O idioma é escolhido em **Configurações → OCR** (padrão `pt-BR`); o modelo é baixado na primeira vez que é usado.
- Selecione o manuscrito e escolha **Converter em texto**; o resultado vira texto editável para correções.

## Manuscrito para matemática

- Modelo opcional no dispositivo (`pix2text-mfr 1.5`, baixado uma vez de uma revisão fixa do Hugging Face em três arquivos verificados por SHA-256) converte manuscrito selecionado em LaTeX, incluindo frações empilhadas, integrais, somas, raízes, derivadas, expressões multivariáveis e notação grega.
- O ONNX Runtime vem incluído; a inferência funciona offline após o download.
- Sem o modelo, uma passagem estrutural embutida oferece reconhecimento básico. Instale/remova o modelo em **Configurações → OCR**.

## Perfis de IA e provedores

- Salve quantos perfis nomeados quiser em **Configurações → OCR**.
- Provedores: **Gemini**, **OpenAI**, **Claude (Anthropic)** e **Personalizado** compatível com OpenAI (Ollama, LM Studio, llama.cpp, servidores próprios).
- Cada perfil guarda provedor, modelo, URL base opcional e chave de API separada.
- Dois seletores de papel:
  - **Padrão leve** — tarefas rápidas: resumos de chat, extração de texto de imagens, nome de chat por IA, **LLM para Resumo**, tarefas leves de fundo.
  - **Padrão de raciocínio** — **Converter manuscrito em LaTeX/Markdown**, modelo padrão do chatbot.
- Os IDs padrão atuais usam modelos com cota gratuita razoável: Gemini `gemini-3.5-flash-lite`, OpenAI `gpt-6-luna`, Claude `claude-sonnet-5-5`. IDs antigos/de cota pesada são atualizados ao carregar; IDs personalizados são preservados.
- A preferência **Modelo para tarefas de fundo** escolhe qual papel usar em tarefas leves; se o papel preferido não estiver configurado, o Polars usa o outro papel utilizável.

## Painel de chatbot

- Painel flutuante arrastável e redimensionável (28%–100% da largura e 35%–100% da altura, salvo nas preferências, com alças nas bordas e cantos) que abre em uma lista de conversas separada para cada nota ou tela, com vários chats nomeados por sessão mantidos entre abas e respostas/nomeação por IA continuando em segundo plano.
- Anexe páginas com especificações como `1-10`, `1,3,5`, página atual ou selecionadas (até 10.000; mais de cinco páginas viram um único PDF em vez de imagens separadas).
- Respostas usam **o idioma do seu último pedido**, independentemente do idioma da nota ou interface; notas, destaques e anexos dão contexto.
- **Nomear com IA** pede ao modelo de fundo (ou selecionado) um título curto a partir do contexto do chat.
- **Otimizações:** usar RAG com tamanho de bloco e top-K configuráveis; embutir notas ao salvar (vetores locais determinísticos de 64 dimensões); ferramentas de nota preguiçosas (metadados + ferramenta `read_note`); janela de mensagens recentes; resumo contínuo de mensagens antigas; enviar só a seleção/parágrafo ativo; extrair imagens para texto uma vez e guardar em cache; remover imagens antigas do histórico; borda máxima de imagem (256–2048 px); miniaturas de baixa resolução; cache de prompt; aparar formatação; limite máximo de tokens de saída (128–8192); largura e altura do painel do chat.

## LLM para Resumo

- Gera resumo e palavras-chave usando o modelo **Padrão leve**.
- Amostra no máximo **quatro páginas representativas** (as duas primeiras para capa/título/curso/instrutor, uma do meio e a última em obras longas) com borda limitada a **768 px**, renderizadas diretamente numa única requisição em vez de percorrer o livro todo.
- O prompt pede resumo em texto simples (máx. 600 caracteres) e até 12 palavras-chave, inclui nomes visíveis de professor/instrutor/leitor/autor com função e tópicos específicos de livro/aula, e nunca inventa nomes.
- Saída normalizada, limitada e escrita no **idioma da interface do app**, independentemente do idioma da nota; nomes próprios e matemática são preservados.
- O resultado abre no editor de metadados compartilhado para revisão antes de salvar. Acione pela barra de seleção ou menus da nota.

## Converter manuscrito em LaTeX

- No menu de contexto da nota no explorador: nota paginada inteira → PDF temporário → páginas rasterizadas (borda longa até 1600 px) → modelo de visão **Padrão de raciocínio**.
- Prompt: apenas corpo LaTeX; manuscrito vira parágrafos, matemática inline `$...$`, exibida `\[...\]`, desenhos ignorados, só comandos LaTeX básicos; nunca inventa conteúdo ilegível.
- Saída sanitizada: cercas de código, preâmbulo/documentclass/usepackage ecoados removidos; `\text{...}` reescrito como `\mathrm{...}`; montado como documento nu `\documentclass{article}` com `\newpage` entre páginas não vazias.
- Salvo pelo seletor de documentos Android como `<nome>.tex`, com progresso e cancelamento. Exige modelo de raciocínio configurado; não roda em telas infinitas.

## Converter manuscrito em Markdown

- Mesmo pipeline de PDF/visão e modelo **Padrão de raciocínio**.
- Prompt pede títulos, listas e tabelas Markdown quando o layout mostrar claramente, com matemática inline `$...$` e exibida `\[...\]`; desenhos ignorados; sem preâmbulo LaTeX.
- Cercas de código removidas, páginas vazias ignoradas, páginas unidas por marcadores invisíveis `<!-- Page N -->`.
- Salvo como `<nome>.md` pelo seletor de documentos, com progresso/cancelamento; apenas notas paginadas.

## Digitalizar traço em traços

Converte foto, imagem digitalizada ou PDF de papel manuscrito/impresso em nova `.pnote` editável de traços reais sensíveis à pressão, descartando o fundo digitalizado.

- **Fonte:** imagem ou PDF multipágina; prévia ao vivo preto-no-branco das bordas.
- **Geometria:** seletor de página, margens de corte, giro em quartos de volta, rotação fina ±15°.
- **Filtros:** brilho/contraste, limiar automático/Sauvola local ou manual, realce automático, inverter para claro-no-escuro, limpeza de ruído, remoção de linhas/paulogravura, modo manuscrito vs. texto impresso.
- **Saída:** cor de tinta (5 predefinições), largura, nome da nota.
- **Receitas por página:** PDFs multipágina aceitam configuração própria por página ou uma receita para todas.
- **Ajuste com IA:** pede ao modelo de visão de fundo os parâmetros de traço por página, mostrando foto + bordas atuais; a resposta é normalizada para receita manual explícita sem realce automático e aplicada como receita da página. Erros/mensagens do provedor aparecem na tela.
- **Rastrear da câmera:** tire foto, arraste os quatro cantos para desperspectivar, aplique filtros/brilho/contraste/inversão/realce, salve como nota digitalizada filtrada ou envie para Digitalizar traço em traços.
- Cada página rastreada vira uma página da nota na proporção original; pressão vem do raio do traço, pontos isolados preservados; fundo removido.

## Texto para manuscrito

- Abra em **Inserir → Texto para manuscrito** em notas paginadas.
- Entradas: texto digitado, caixa de texto selecionada, arquivo `.txt`/Markdown/LaTeX importado ou PDF (até 100 páginas).
- Markdown/LaTeX preservam títulos, listas, tabelas e matemática inline/exibida como objetos editáveis de texto/matemática/tabela; o corpo vira formas sólidas de contorno de glifos manuscritos fluindo em novas páginas.
- Escolha tamanho da letra 12–32 pt; opcionalmente substitua a caixa selecionada; toda conversão é uma única ação desfazível.
- PDFs: páginas com camada de texto viram manuscrito/matemática/tabela; páginas só com imagem são rastreadas em traços; páginas ilegíveis são informadas.

## Digitalizar páginas

- Digitalização multipágina em **Inserir → Digitalizar páginas** ou toque longo.
- Captura por câmera/galeria, corte automático ou quatro cantos arrastáveis com lupa, filtros Original/Cinza/Tinta/Melhorado, brilho/contraste, giro em quartos, reordenar/excluir, prévia ao vivo e inserção de todas as páginas em notas/telas em cascata a partir do ponto escolhido.

## Comportamento das requisições de IA

- Gemini usa cabeçalho `x-goog-api-key`; OpenAI usa `/v1/chat/completions` com `max_completion_tokens` e esforço de raciocínio; Anthropic usa `/v1/messages`; endpoints personalizados usam formato de chat-completions compatível com OpenAI.
- Respostas vazias/cortadas por limite mostram erro legível em vez de tela em branco.
- Tarefas leves de visão usam uma imagem por requisição para evitar estourar cotas; imagens são limitadas pela borda máxima das preferências.
