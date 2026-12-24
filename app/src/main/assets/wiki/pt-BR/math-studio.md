# Math Studio

O Math Studio é um espaço matemático em tela cheia aberto pelo item **Math Studio** da barra de ferramentas, ou enviando fórmulas, expressões de texto/fluxo ou manuscrito reconhecido para ele. Cada nota guarda seu próprio snapshot do espaço de trabalho entre fechar/reabrir e exportar.

## Controles compartilhados

- **Dez abas** no topo (rolagem horizontal): Calculadora, Solver, Gráfico 2D, Gráfico 3D, Campos, Cálculo, Dados, Simbólico, Unidades e Referência.
- **Fechar/salvar:** o botão voltar salva o espaço de trabalho na nota e retorna à página/tela. Um salvamento automático com atraso mantém o espaço mesmo se o app fechar.
- **Inserir resultados de volta:** abas gráficas têm **Inserir gráfico** (PNG) e **Inserir animação** (quadro PNG); Solver/Simbólico podem inserir LaTeX na nota/tela; resultados matemáticos viram matemática editável.
- **Enviar seleções:** selecione uma fórmula ou tabela na página/tela e escolha o destino no Math Studio — Simbólico, Solver, Gráfico 2D, Gráfico 3D ou Dados (tabelas importam como dados). `r = …` polar, `y = …`/`f(x) = …` cartesiano e equações implícitas são encaminhados corretamente.
- **Instâncias do Math Studio:** **Inserir → Instância do Math Studio** fixa um ícone móvel de 48 px numa página ou tela. Renomeie e escolha entre seis cores de paleta (não redimensionável); tocar nele (ou **Abrir Math Studio** no menu de seleção) abre um espaço independente guardado no documento (`studioJson`). Várias instâncias independentes são permitidas; excluir o item fecha o estúdio.
- **Persistência:** variáveis/histórico da calculadora, escolhas do solver, gráficos, campos, entradas simbólicas, unidades e laboratório de dados são restaurados; quadros de animação podem ser reabertos pelo selo de reprodução para repetir a configuração.

## Calculadora

- **Entrada e teclado:** campo monoespaçado com **Calcular**, **Limpar**, alternância **DEG/RAD** e teclado de calculadora.
- **Teclas:** dígitos, `.`, `+`, `−`, `×`, `÷`, parênteses, `=`, `C`, apagar, `Ans`, `π`, `e`, `i`, `%`, fatorial `n!`, potências `x²`/`xʸ`, `1/x`, raiz quadrada e funções `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `sinh`, `cosh`, `tanh`, `ln`, `log`, `rand()`, `randint(...)`, `randn()`.
- **Números complexos** são suportados; resultados mostram valores reais ou complexos.
- **Variáveis nomeadas:** digite `nome = expressão` para guardar uma variável e reutilizá-la. Atribuições e valores aparecem acima da entrada.
- **`ans`:** contém a última resposta; após `=`, operadores continuam calculando a partir de `ans`.
- **Histórico:** até 60 cálculos recentes, mais novos primeiro; toque num item para reutilizar a expressão. Limpe pelo controle do cabeçalho.
- **Enviar para Unidades:** um resultado real pode iniciar o conversor de unidades.
- **Abrir Referência:** abre a aba Referência no modo inserir-no-cursor para colocar a constante/função na calculadora.

## Solver

Aceita expressões comuns ou LaTeX (o teclado matemático escreve LaTeX; `LatexToExpr` converte). Escolha uma **operação**, **variável** (padrão `x`), limites/ponto/ordem opcionais e método **Auto**, **Simbólico** ou **Numérico**.

| Operação | O que faz |
| --- | --- |
| `=` Avaliar | Avalia a expressão, inclusive valores complexos. |
| Simplificar | Simplifica simbolicamente para uma forma exata. |
| `d/dx` Derivada | Derivada simbólica de ordem 1–4 em relação à variável escolhida. |
| `∫ dx` Integral | Integral indefinida simbólica; se não houver antiderivada elementar, use definida numérica. |
| `∫ₐᵇ` Definida | Integral definida entre limites inferior/superior. Simbólico usa a antiderivada; Auto/Numérico usam Simpson adaptativo (ou quadratura imprópria para limites infinitos) com estimativa de erro e contagem de avaliações. |
| `f′(at)` Derivada no ponto | Derivada numérica por diferenças centrais de ordem 0–6 no ponto escolhido. |
| `lim` Limite | Limite bilateral em um ponto; simbólico primeiro, numérico como reserva. |
| Taylor | Polinômio de Taylor em torno do ponto, ordem até 24, com frações e LaTeX. |
| Resolver | Raízes de polinômio no plano complexo simbolicamente, ou raiz numérica a partir do palpite com bisseção em `[de, até]` como reserva. |
| EDO | Integra `y′ = f(x,y)` de `x₀,y₀` até `x₁` com **Euler**, **Ponto médio**, **Heun**, **Runge–Kutta 4** ou **Dormand–Prince 45**; plota a curva e informa `y(x₁)`. |
| Monte Carlo | Estima integral definida em `[de, até]` com número de amostras e semente escolhidos; informa erro ± erro padrão e plota convergência. |

Os resultados mostram valor exato/fração ou numérico, linha de detalhe, prévia LaTeX quando disponível e ação **Inserir resultado**.

## Gráfico 2D

- **Modos:** Cartesiano `y = f(x)`, Polar `r = f(θ)`, Paramétrico `(x(t), y(t))`, Implícito `F(x,y) = 0` e domínio complexo `f(z)`.
- **Várias curvas:** adicione até seis expressões/curvas por família; cada entrada tem visibilidade, cor e domínio opcional. Paramétricas usam intervalo `t`; polar usa voltas; implícito/complexo usam domínio x/y.
- **Controles:** gestos de mover/zoom, janela x/y explícita, grade, redefinir vista, animação `t` e botões inserir/inserir animação.
- **Domínio complexo:** cores mapeiam a fase complexa e o módulo modela o gráfico.
- **Estilo:** moldura adaptada ao tema, cores automáticas, seletor de cor por entrada, legenda e notas de rodapé da curva.

## Gráfico 3D

- **Modos:** Cartesiano `z = f(x,y)`, Cilíndrico, Esférico, Paramétrico `(x(u,v), y(u,v), z(u,v))`, Superfícies implícitas e componentes complexos (real, imaginário, módulo, argumento).
- **Superfícies:** adicione/remova várias superfícies por modo, cada uma com visibilidade, cor e domínios de parâmetros quando aplicável.
- **Câmera e domínio:** orbite arrastando, zoom por pinça, predefinições/redefinir vista, caixa x/y/z explícita, **Bloquear domínio** para a pinça mover a câmera em vez da caixa, grade, resolução (14–72) e rampa de cores de altura/valor.
- **Animação:** tempo `t` opcional, inserir quadro atual ou tira de animação; tocar no selo inserido reabre a configuração.

## Campos

- **Modos:** Escalar 2D, Vetorial 2D `(P,Q)`, Escalar 3D e Vetorial 3D `(P,Q,R)`.
- **Vários campos:** adicione/remova entradas com visibilidade e cor.
- **Região e amostragem:** intervalos x/y/z explícitos, centro da vista, densidade, grade, colorir por valor, paleta (Jet e outras) e nível para isosuperfícies escalares 3D.
- **Caminho/superfície:** amostre o campo somente ao longo de uma curva 2D `C(s)` ou superfície 3D `S(u,v)`; edite caminhos paramétricos e intervalos.
- **Sonda:** mova/defina coordenadas da sonda para ler o valor/vetor no ponto.
- **Inserir:** imagem estática ou quadro de animação; rampa de cores e rótulo de altura podem acompanhar o gráfico.

## Cálculo

Seis ferramentas numéricas com **Calcular**, resultado, detalhe, erros e gráfico quando há pontos:

- **Derivada:** derivada numérica de ordem 0–12 em um ponto por diferenças centrais.
- **Integral:** integral definida com **Simpson adaptativo**, **Gauss–Legendre** ou **Romberg**; mostra valor, erro estimado e avaliações.
- **EDO:** resolve `dy/dx = f(x,y)` em `[x₀,x₁]` com número de passos e **Euler**, **Ponto médio**, **Heun**, **RK4** ou **Dormand–Prince 45**; plota a trajetória.
- **Raiz:** encontra raiz com **Bisseção** em `[esquerda,direita]`, **Newton** a partir de um palpite ou **Secante**; mostra raiz/iterações/resíduo.
- **Limite:** limite numérico bilateral em um ponto.
- **Série:** somas parciais de sequência/série de `de` a `até`, com gráfico de convergência.

## Laboratório de dados

- **Importar dados:** cole CSV/TSV/texto, importe de tabela existente por seleção ou edite pontos no editor. Escolha modo (tabela de dados ou pares/séries) e substituir/adicionar.
- **Séries:** várias séries; renomeie, mostre/oculte, escolha cor e estilo (**Sólido**, **Tracejado**, **Pontilhado**, **Desligado**); alterne pontos, barras de erro x/y, preenchimento sob a curva, spline suave e tangentes.
- **Ajustes:** **Linear**, **Polinomial** (grau), **Exponencial**, **Logarítmico**, **Potência** e **Gaussiano**, com detalhes do resultado e curva sobreposta.
- **Suavização:** **Média móvel** ou **Mediana** com janela.
- **Eixos e escala:** rótulos x/y, mín/máx x/y explícitos ou **Ajustar domínio automaticamente**, escalas **Linear**, **Log10** ou **Potência** com expoente personalizado, alvo de marcações, grade e paletas **Studio**, **Tableau**, **Pastel**, **Neon**.
- **Tangentes:** segmentos opcionais com quantidade e intervalo `[de,até]` ou faixa dos dados.
- **Inserir:** insere imagem do gráfico; exportação usa o mesmo pipeline de renderização.

## Simbólico

Informe expressão, variável, ponto `em` e ordem, depois execute:

- **Derivada** e **Segunda derivada** (`d/dx`, `d²/dx²`)
- **Integral** (indefinida simbólica)
- **Simplificar** e **Expandir**
- **Taylor** em torno de `em` até `ordem` (1–24)
- **Resolver** raízes de polinômio no plano complexo
- **Limite** quando a variável tende a `em`

Resultados mostram texto exato/fração, detalhe e LaTeX; use **Inserir** para colocar uma fórmula na nota.

## Unidades

- **Categorias:** Comprimento, Massa, Tempo, Temperatura, Corrente elétrica, Quantidade de substância, Intensidade luminosa, Ângulo, Área, Volume, Velocidade, Aceleração, Força, Energia, Potência, Pressão, Frequência, Carga, Tensão, Capacitância, Resistência, Condutância, Fluxo magnético, Densidade de fluxo magnético, Indutância, Radioatividade, Dose absorvida, Dose equivalente, Atividade catalítica, Dados, Densidade, Viscosidade dinâmica, Viscosidade cinemática, Número de onda.
- **Converter:** informe valor/expressão, escolha categoria e unidades de/para, inverta e veja o resultado.
- **Equivalentes:** tabela do mesmo valor em todas as unidades da categoria.
- **Usar na Calculadora:** devolve o valor real convertido à Calculadora e avalia.

## Referência

Catálogo pesquisável de funções e constantes com filtros de categoria e aliases. Toque para inserir na Calculadora (no cursor quando aberta pela Calculadora) ou substituir a expressão ativa.

- **Categorias de funções:** Elementares, Aleatórias, Números complexos, Trigonometria, Funções especiais, Bessel e Airy, Elípticas e ortogonais, Harmônicos esféricos, Teoria dos números, Ondas e formas.
- **Destaques:** aritmética/arredondamento (`abs`, `sign`, `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod`, `hypot`, `clamp`); aleatórias (`rand`, `randint`, `randn`, `randseed`); raízes/logs (`sqrt`, `cbrt`, `root`, `exp`, `ln`, `log`, `log2`, `logn`, `sinc`); complexos (`re`, `im`, `arg`, `conj`); trig/hiperbólicas e inversas; gama/beta/fatorial/binomial/erro/Fresnel/zeta/polilog/integrais/Lambert W/AGM/Bernoulli/gama e beta incompletas/hipergeométrica; Bessel J/Y/I/K e Airy Ai/Bi; elípticas K/E/Pi e polinômios de Legendre/Legendre associados/Hermite/Laguerre/Chebyshev; harmônicos esféricos; teoria dos números (`gcd`, `lcm`, `isprime`, `prime`, `totient`, `mobius`, `sigma`, `fib`, `partitions`); ondas/formas (`heaviside`, `square`, `triangle`, `sawtooth`, `gauss`, `lorentzian`, `bump`).
- **Constantes:** `pi`, `tau`, `e`, `i`, `phi`, `gamma_e`, `inf`, `nan` e físicas `c`, `hbar`, `h`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, `sigma_sb` (e aliases comuns).

## Teclado matemático

Disponível ao editar fórmulas em texto contínuo e na entrada do Solver/simbólico:

- **Bloco numérico/operadores:** dígitos, operadores, `x`, `y`, parênteses.
- **Páginas de funções:** frações, potências, índices, raízes (quadrada/cúbica/n), valor absoluto, modelos de derivada/integral, somatórios, limites, infinito, seta, trig/log/exp, `π`, `e`, símbolos de comparação/igualdade, letras gregas e `Δ`.
- **Página ABC/letras:** A–Z, a–z, gregas minúsculas/maiúsculas, `∂`, `∇`.
- **Controles:** pontos/deslize de páginas, limpar/fechar, apagar, mover cursor esquerda/direita e Enter. `#` marca onde fica o cursor e onde seleção é envolvida por modelos.

## Animação e inserção

Gráfico 2D, Gráfico 3D e Campos usam um tempo compartilhado `t` com intervalo, passos, reproduzir/pausar e compartilhamento opcional do parâmetro (`shareT`). Inserir animação cria uma tira de imagens com selo de reprodução; tocar no selo reabre o Math Studio com a configuração restaurada e tocando. Inserções estáticas criam imagens PNG na nota/tela.
