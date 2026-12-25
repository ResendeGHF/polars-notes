# Referência de Configurações

As alterações em Configurações aplicam-se imediatamente e salvam automaticamente. Use a busca no topo para achar ajustes por nome ou descrição; cada categoria também tem **Redefinir esta página**.

## Aparência

- **Ícone do app:** escolha entre os ícones integrados para a gaveta de apps: **Clássico** (urso em polígonos) e os ícones de átomo **Azul**, **Verde**, **Inverso**, **Laranja**, **Rosa**, **Roxo**, **Vermelho**, **Sólido** e **Amarelo**. Cada um troca o alias real na gaveta de apps. O Android só permite que ícones integrados substituam o ícone da gaveta de apps, então a importação de ícones personalizados não é oferecida. Mais opções integradas podem ser adicionadas em atualizações futuras.
- **Tema:** Sistema, Escuro, Claro ou Preto OLED.
- **Cores do sistema / Cores:** cores do papel de parede no Android 12+ ou semente de destaque/superfície personalizada; estilos Material Suave (Tonal Spot), Vívido (Vibrant), Original (Fidelity), Divertido (Expressive), Fresco (Fruit Salad), Limpo (Rainbow), Discreto (Neutral), Escala de cinza (Monochrome).
- **Contraste:** de reduzido a alto.
- **Forma:** cantos Retos, Arredondados ou Suaves.
- **Vidro líquido:** desfoque experimental no Android 12+ com Intensidade; Início e telas ficam sólidos.

## Barra de ferramentas

- **Estilo:** fixa ou flutuante; posição Superior, Inferior, Esquerda ou Direita; tamanho Compacto, Regular ou Confortável.
- **Espaços de trabalho:** A página Barra de ferramentas mostra uma prévia ao vivo da barra atual de Polars Notes ou Polars Canvas. Configurar barras de ferramentas abre um estúdio em dois painéis com prévia do dispositivo, abas Barra / Tamanho e posição / Elementos, categorias de ferramentas pesquisáveis com descrições, seções e faixas por arrastar e soltar, espaços salvos da Polars, modelos prontos e visibilidade de formas/conectores.
- **Cores e formas:** quantidade de cores na barra e ocultar formas/conectores não usados.
- **Barras divididas:** compartilhar uma barra dividida entre notas e telas ou manter layouts separados; escolher estilo misto/compartilhado.

## Caneta e stylus

- **Botões laterais 1 e 2:** ação ao segurar (Borracha, Mover, Selecionar, Nenhuma) e ao clicar (Desfazer, Refazer, alternâncias, Página anterior, Ajustes da ferramenta, Ocultar abas, Debug, Nenhuma).
- **Suspensão:** usar botão de Borracha/Mover durante hover em canetas suportadas.
- **Toque duplo:** mapear toque duplo do corpo da stylus para uma ação.
- **Formas e rotação:** Encaixar traços segurados em formas; Ajustar rotação com Passo de Desativado, 1°, 15°, 30°, 45°, 90° ou 180° (também no modal Selecionar/Laço).
- **Calibração da stylus:** mira guiada + campos de deslocamento X/Y e redefinir.

## Toque e teclas

- **Desenhar com o dedo:** desligado = dedo move e dois dedos dão zoom; ligado permite desenhar com dedo.
- **Inércia da rolagem** após um toque rápido.
- **Mover com zoom travado:** um dedo, dois dedos ou nenhum.
- **Toques multi-dedo:** ações para toques de dois, três e quatro dedos.
- **Teclas de volume viram páginas.**
- **Rejeição de palma** e comportamento dedo/borracha conforme exposto.

## Notas

- **Iniciar em tela cheia**, **Manter tela ligada**, **Abrir arquivos em abas**.
- **Margem da página** (0 = até a borda) e **Ocultar bordas da página**.
- **Limites de zoom:** zoom mínimo/máximo em porcentagem para notas e separadamente para telas.
- **Desempenho:** orçamento de cache (MB), orçamento de abas (MB; 0 = automático), buffering frontal desativado para aparelhos mais lentos.

## Novas notas

- **Modelo de nome:** tokens de data/hora `YYYY`, `MM`, `DD`, `HH`, `mm`, `ss` e `#` para o próximo número livre; prévia ao vivo.
- **Tamanho/orientação padrão** ou largura/altura personalizada em milímetros, **cor da página**, modelo/padrão de página.
- **Inverter cores por padrão** apenas em novas notas/telas; arquivos existentes não mudam.
- Padrões valem só para novas notas.

## Texto

- **Atalhos Markdown** (`#`, `-`, `**negrito**`) e **Comandos de barra** no início de palavra.
- **Detectar equações** (`$...$`, `$$...$$`) e **Traduzir títulos de destaques** (desligado mantém Note, Tip, Important, Warning e Caution em inglês).
- **Idioma padrão de código** e tema Helix `.toml` importado.
- **Fontes:** importe `.ttf`/`.otf` nos seletores; remova fontes personalizadas. Famílias incluídas e tokens genéricos Sans/Serif/Mono/Hand estão disponíveis.

## Início e arquivos

- Início abre na pasta raiz, última pasta ou prateleiras Recentes/Fixados; layout padrão do explorador e layouts do seletor.
- Explorador: seções da barra lateral, visualizações por pasta, contagens de pasta, extensões, arquivos/pastas com ponto, estilo de data, toque abre vs. pré-visualiza.
- **Nomes de cores:** nomes legíveis para códigos de cor.
- **Dias na Lixeira** (0 exclui na hora; `TRASH_FOREVER` mantém até esvaziar); **Importar PDFs como** Perguntar/PDF/Nota; importação automática de `.sdocx` (desligada; apaga original só após gravar).
- **Marcadores de títulos de PDF** na exportação.
- Opções relacionadas a foto/Digitalizar páginas/leitor somente leitura.

## Sincronização

- **Baixar notas:** ao abrir ou automaticamente; **intervalo de sincronização** em minutos (0 manual); **apenas Wi‑Fi**.
- Conectar/desconectar pasta do Drive e status; tratamento de pastas criptografadas; registro de sincronização; pareamento do companheiro desktop.

## OCR

- **Idioma de manuscrito** e baixar/excluir modelo.
- **Modelo de fórmulas matemáticas** instalar/remover.
- **Perfis de LLM:** perfis nomeados de provedor/modelo/endpoint/chave; seletores de padrão Leve e Raciocínio.
- **Otimizações de LLM:** RAG ligado/desligado, tamanho de bloco, top-K, embutir ao salvar, ferramentas de nota preguiçosas, janela de chat, resumo contínuo, enviar seleção ativa, extrair imagens uma vez, remover imagens antigas, borda máxima de imagem, baixa resolução, cache de prompt, papel do modelo de fundo, aparar formatação, limite de tokens de saída, largura do chat.

## Segurança

- Pastas criptografadas/cofres, gerenciamento de chaves OpenPGP (gerar/importar/exportar/excluir), importação/exportação de notas criptografadas e opções de bloqueio do app/biometria quando disponíveis.

## Dispositivo

- Informações do dispositivo/armazenamento, HUD de depuração, serviços de gravação/compartilhamento, redefinir esta página, redefinir tudo. Redefinir tudo volta preferências aos padrões mantendo notas, fontes/tema de código importados e arquivos pessoais.
