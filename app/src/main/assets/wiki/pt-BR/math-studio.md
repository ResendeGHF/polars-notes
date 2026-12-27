# Math Studio e Calculadora

O Math Studio é o espaço de trabalho matemático em tela cheia do Polars. Ele combina calculadora científica e de números complexos, álgebra simbólica, cálculo numérico, gráficos 2D/3D, campos vetoriais/escalares, Laboratório de dados, calculadora de **Matriz**, **Notebook Python**, conversão de unidades e referência pesquisável de fórmulas. Cada nota tem um espaço de trabalho principal salvo, e cada botão de **instância do Math Studio** colocado tem seu próprio espaço de trabalho privado completo. Resultados podem ser inseridos de volta como matemática/fórmulas editáveis, tabelas/números nativos ou imagens.

A mesma linguagem de expressões é usada em todas as abas. Depois de entender a sintaxe da calculadora abaixo, ela funciona no Solver, em gráficos, no Laboratório de dados e em Matriz também. O LLM/VLM opcional pode operar cada aba por meio de 39 ferramentas seguras (consulte [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md)).

## Início rápido

1. Abra o **Math Studio** pelo botão `ƒ` na barra de ferramentas de uma nota ou tela. Ele restaura o último painel salvo antes do primeiro quadro (apenas a Calculadora se nenhum painel foi salvo).
2. Digite `2 + 3 * 4` e pressione **Avaliar**. A resposta é `14`. O resultado substitui a entrada para que um operador possa continuar a partir dele.
3. Limpe e digite `x = 3`, depois pressione **Avaliar**. Em seguida digite `x^2 + 2x + 1`: a multiplicação implícita dá `16`.
4. Experimente `sqrt(-1)` (mostra `i`), `exp(i*pi)` (mostra `-1`) e `sin(pi/2)` (mostra `1` no modo RAD).
5. Mude para **Solver** para obter formas exatas, derivadas, integrais, limites, raízes ou EDOs. Use **Inserir resultado** ali para colocar uma fórmula na nota.
6. Mude para **Gráfico 2D** e digite `sin(x)` ou `x^2 - 2`, depois use **Inserir gráfico** para colocar um PNG na página.
7. Experimente **Matriz** (por exemplo, adicione `A = [[1,2],[3,4]]` e avalie `det(A)`, depois **Inserir resultado** para colocar uma tabela/número nativo) e **Python** (pressione **Iniciar mecanismo**, execute uma célula e use **Colocar** para a saída). Abrir Python não inicia o mecanismo automaticamente.
8. Pressione o botão voltar para fechar o estúdio. O espaço de trabalho é salvo; reabrir restaura o painel exato mais entrada/variáveis/histórico da calculadora, escolhas do Solver, gráficos, campos, cálculo, dados, entradas de matriz, células/saídas Python, unidades e entradas simbólicas.

## Entrar, sair e inserir trabalho

- **Pela barra de ferramentas:** toque em `ƒ` na barra de ferramentas de uma nota paginada ou tela.
- **A partir de uma seleção:** selecione uma equação, expressão ou tabela e escolha um destino do Math Studio no menu de seleção. Tabelas/CSV vão para o Laboratório de dados; equações com `y = …`/`f(x) = …` vão para 2D Cartesiano; `r = …` vai para Polar; equações com `x`/`y` vão para 2D Implícito; `z = …` vai para 3D Cartesiano; outras expressões vão para Solver/Simbólico.
- **Instância do Math Studio:** **Inserir → Instância do Math Studio** (ou o cartão de instância do Math Studio no menu Inserir) coloca um selo de calculadora móvel de 48 px em uma página ou tela. Dê a ele um nome e uma das seis cores da paleta em seu menu de seleção; toque nele para abrir seu próprio espaço de trabalho privado, separado do espaço principal da nota e de todas as outras instâncias. Excluir o ícone fecha seu estúdio; um Studio aberto de um ícone excluído detecta a obsolescência e fecha.
- **Instâncias criadas por LLM:** por padrão, quando o chatbot realiza trabalho no Math Studio, ele cria uma nova instância com nome descritivo específico da tarefa, coloca seu botão, armazena todo o trabalho nela e a reutiliza para etapas relacionadas naquela solicitação. Você também pode pedir ao modelo para criar ou continuar uma instância nomeada. Consulte [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md).
- **Fechar e salvar:** a seta voltar armazena o espaço de trabalho na nota/instância e retorna à página. Um salvamento ao vivo com debounce também roda enquanto o estúdio está aberto, e alterações no snapshot da instância agendam o salvamento automático da nota/tela, para que uma saída súbita do aplicativo preserve o trabalho.
- **Inserir do Solver ou Simbólico:** após um cálculo, toque em **Inserir resultado** para colocar a fórmula como matemática editável na nota ou tela atual.
- **Inserir de gráficos ou campos:** toque em **Inserir gráfico** para uma imagem PNG, ou em **Inserir animação** para inserir uma tira com selo de reprodução. Tocar nesse selo reabre o Math Studio com a configuração restaurada e reproduzindo.
- **Inserir de Matriz:** **Inserir resultado** coloca matrizes como tabelas nativas, escalares como números e resultados de várias partes (LU, SVD, autovalores, QR) como tabelas/números nativos rotulados empilhados como uma única seleção.
- **Inserir de Python:** saídas ricas (Markdown, texto/LaTeX, tabelas/arrays/matrizes, gráficos/imagens) têm ações **Colocar** que criam itens nativos de texto/fórmula/tabela/imagem na nota ou tela ativa.
- **Observação sobre a Calculadora:** a aba Calculadora em si não tem botão Inserir na interface. Para colocar uma fórmula numérica em uma nota, use Solver → `=` Avaliar → **Inserir resultado**, ou use a ferramenta de VLM `math_calculator_insert_result` pelo chat. Resultados da Calculadora também podem ser enviados para a aba **Unidades**.

## Sintaxe de expressões

### Números, operadores e precedência

| Sintaxe | Significado | Exemplos |
| --- | --- | --- |
| `+` `−` `*` `/` | Aritmética; use parênteses para substituir a precedência | `(2+3)*4 = 20` |
| `^` | Potência, associativa à direita | `2^3^2 = 2^(3^2) = 512`; `e^x` |
| `%` | **Resto/módulo, não porcentagem** | `17 % 5 = 2`; escreva porcentagens como `x/100` |
| `!` | Fatorial pós-fixado | `5! = 120`; `n!` funciona com variáveis |
| `2x`, `3(x+1)`, `2pi` | Multiplicação implícita | `2x` significa `2*x` |
| `−` unário | Negação; observe que `-2^2` é `-(2^2)` | `(-2)^2 = 4` |
| `<` `<=` `>` `>=` `=` `!=` | Comparações retornam 1 ou 0 | `2 < 3` retorna `1` |
| `and`, `or` | AND / OR lógico em valores diferentes de zero | `1 and 0` retorna `0` |

Notação científica funciona: `1.5e-3` significa `0.0015`. Potências têm precedência maior que multiplicação, e `2^3^2` é interpretado da direita para a esquerda. Use parênteses livremente para evitar ambiguidade.

### Nomes, constantes e variáveis

- Nomes começam com uma letra ou `_` e podem conter letras, dígitos e `_`. Maiúsculas/minúsculas são aceitas; nomes de funções/constantes são correspondidos sem diferenciar maiúsculas de minúsculas.
- Constantes integradas incluem `pi` (ou `π`), `tau`, `e`, `i` (ou `j`), `phi`, `gamma_e`, `inf`/`infinity`/`∞`, `nan` e constantes físicas como `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV` e `sigma_sb`.
- Na **Calculadora**, atribuir `name = expression` armazena o valor naquele espaço de trabalho. A variável salva aparece acima do campo de expressão e permanece disponível até o estúdio ser fechado. Exemplo: `a = 2`, depois `b = a^2 + 1`, depois `sqrt(b)`.
- `ans` sempre contém o último valor calculado, incluindo valores complexos. Após avaliar, `ans` pode ser usado na próxima expressão.
- No **Solver**, em gráficos e campos, os nomes de variáveis são vinculados pela aba: `x` em 2D Cartesiano, `theta` em polar, `t` em paramétrico/animações, `x,y` em 3D Cartesiano e 2D implícito, `x,y,z` em campos 3D e `z`/`re`/`im` em modos complexos.

### Funções e tarefas comuns

Chamadas de função usam parênteses, como `sin(x)`. Algumas funções unárias também aceitam um argumento sem parênteses (`sin x`, `sqrt 2`, `ln x`), mas os parênteses são mais claros e evitam surpresas de precedência; escreva `sin(x)^2` em vez de `sin^2(x)` em texto simples.

| Tarefa | Sintaxe | Exemplo |
| --- | --- | --- |
| Raiz quadrada/cúbica/enésima | `sqrt(x)`, `cbrt(x)`, `root(x, n)` | `root(27, 3) = 3`; `sqrt(-1) = i` |
| Log natural/base 10/base b | `ln(x)`, `log(x)`, `log(x, b)` | `ln(e^2) = 2`; `log(1000) = 3` |
| Trig e trig inversa | `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `atan2(y,x)` | `sin(pi/2) = 1` |
| Hiperbólicas | `sinh`, `cosh`, `tanh` e inversas | `sinh(0) = 0` |
| Auxiliares complexos | `re(z)`, `im(z)`, `arg(z)`, `conj(z)`, `abs(z)` | `abs(3+4i) = 5` |
| Arredondamento/combinação | `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod(a,b)`, `hypot(x,y)`, `clamp(x,lo,hi)` | `floor(2.7) = 2` |
| Aleatório | `rand()`, `randint(a,b)`, `randn()`, `randseed(n)` | `randseed(42)` torna valores aleatórios posteriores repetíveis |
| Funções especiais | `gamma`, `zeta`, `erf`, `factorial`, `binomial(n,k)`, Lambert W, Bessel, Airy, elípticas, polinômios ortogonais, teoria dos números | `gamma(5) = 24`; `zeta(2) ≈ 1.644934` |
| Ondas/formas | `heaviside`, `square`, `triangle`, `sawtooth`, `gauss(x,mu,sigma)`, `lorentzian`, `bump` | `gauss(x, 0, 1)` |

`log(100) = 2` e `ln(e) = 1` são a fonte mais comum de confusão: `log` sozinho é base 10, enquanto `ln` é log natural. Use `log(x, 2)` ou `log2(x)` para base 2.

### Somas, produtos e ligações encadeadas

`sum(variable, from, to, body)` soma um corpo em um intervalo inteiro; `prod(...)` multiplica. Exemplos:

- `sum(n, 1, 10, n) = 55`
- `prod(k, 1, 4, k) = 24`
- `sum(n, 0, 10, x^n / n!)` aproxima `e^x`
- Forma encadeada: `sum(n, 0, 10)(x^n / n!)`, ou aninhada `sum(n,1,2)(prod(m,1,2)(n*m))`

A variável de índice é local à soma/produto e restaura seu valor anterior depois.

### Ângulos, números complexos e lacunas

- A Calculadora tem um chip **RAD/DEG**. Ele muda como `sin`, `cos`, `tan` e trig inversa interpretam ângulos ali. Solver e gráficos avaliam ângulos em radianos; para plotar graus, converta explicitamente, por exemplo `sin(x*pi/180)`.
- Números complexos usam `i` (ou `j`). `sqrt(-1)` retorna `i`; `exp(i*pi)` retorna `-1`; `(2+3i)*(4-i) = 11+10i`.
- Gráficos reais mostram uma lacuna onde a expressão tem uma parte imaginária significativa ou é indefinida, em vez de desenhar uma curva enganosa. É por isso que `sqrt(x)` começa em `x = 0` e `ln(x)` começa em `x > 0`.

## Aba Calculadora

### Guia da tela

- **Campo de expressão:** entrada grande em fonte monoespaçada. Digite diretamente ou use o teclado abaixo. Pressione Enter/Concluído ou **Avaliar** para calcular.
- **Campo de resultado:** após a avaliação, a resposta formatada é colocada no mesmo campo. Erros aparecem abaixo em vermelho.
- **Leitura de variáveis:** quando existem variáveis, seus nomes e valores são mostrados acima do campo.
- **Chip DEG/RAD:** alterna radianos/graus para funções trigonométricas.
- **Teclado:** dígitos, `.`, `+`, `−`, `×`, `÷`, parênteses, `=`, `C` (limpar), backspace, `Ans`, `π`, `e`, `i`, `%`, fatorial, potências, recíproco, raiz quadrada, funções trig/log/hiperbólicas, `rand()`, `randint(...)` e `randn()`.
- **Enviar para unidades:** quando a última resposta é um valor real finito, abre a aba Unidades preenchida com esse valor.
- **Referência:** abre a aba Referência com modo de inserção no cursor, para que escolher uma função ou constante a insira na expressão atual da calculadora.
- **Histórico:** em telas largas, a coluna de histórico lista cálculos recentes; em telas estreitas, fica disponível abaixo/ao lado da calculadora. Toque em uma entrada para colocar sua expressão de volta na entrada. O histórico mantém até 60 entradas, mais novas primeiro, e tem seu próprio controle **Limpar**. Somente uma nova avaliação adiciona histórico; digitar não adiciona.

### Como a avaliação funciona

- **Encadear após `=`:** depois de uma resposta, digitar um operador como `+`, `−`, `*`, `/`, `^`, `%` ou `)` continua a partir da resposta exibida. Digitar um número ou nome novo começa uma expressão limpa.
- **Atribuições:** a entrada completa `name = expression` armazena o valor e define `ans`; nomes inválidos são tratados como expressões normais e produzem um erro.
- **Erros:** erro de sintaxe, símbolo desconhecido, resultado não finito do tipo divisão por zero ou número ilegível exibe um erro e mantém a resposta anterior intacta. Corrija a entrada e avalie novamente.
- **Exibição complexa:** resultados reais aparecem normalmente; resultados complexos aparecem na forma `a + bi`/`a − bi`. `ans` mantém o valor complexo completo mesmo que a exibição o arredonde.

### Exemplos resolvidos

| Entrada | Resultado | O que mostra |
| --- | --- | --- |
| `2 + 3 * 4` | `14` | Multiplicação precede adição |
| `(2 + 3) * 4` | `20` | Parênteses substituem a precedência |
| `2pi * 3` | `18.8495559…` | Multiplicação implícita e constantes |
| `2^3^2` | `512` | Potências associativas à direita |
| `17 % 5` | `2` | `%` é resto/módulo, não porcentagem |
| `5!` | `120` | Fatorial |
| `sqrt(-1)` | `i` | Raiz quadrada complexa |
| `(2 + 3i) * (4 - i)` | `11 + 10i` | Aritmética complexa com `i` |
| `exp(i*pi)` | `-1` | Identidade de Euler |
| `abs(3 + 4i)` | `5` | Módulo complexo |
| `x = 3`, depois `x^2 + 2x + 1` | `16` | Variável armazenada e multiplicação implícita |
| `ans^2` após `sqrt(2)` | `2` | `ans` contém o resultado anterior |
| `sin(pi/2)` em RAD | `1` | Modo radianos |
| `sin(30)` em DEG | `0.5` | Modo graus |
| `log(1000)` / `ln(e^2)` | `3` / `2` | Log base 10 versus log natural |
| `root(27, 3)` | `3` | Raiz enésima |
| `sum(n, 1, 100, n)` | `5050` | Somatório |
| `prod(k, 1, 5, k)` | `120` | Produto |
| `\frac{1}{2} + \frac{1}{4}` | `0.75` | LaTeX colado ou digitado pelo teclado matemático |
| `\int_{0}^{1} x^2 dx` | `0.333333…` | Conversão de integral LaTeX |

## Aba Solver

O Solver aceita sintaxe comum da calculadora ou LaTeX (o teclado matemático e a inserção de caligrafia/LaTeX produzem LaTeX, que é convertido para a sintaxe do mecanismo). Escolha uma **operação**, a **variável** (padrão `x`), quaisquer campos extras mostrados para essa operação e, opcionalmente, um **método**:

- **Automático:** tenta simbólico primeiro e recorre ao numérico quando a forma exata não está disponível.
- **Simbólico:** exige um resultado fechado/antiderivada/polinomial e informa um erro quando não existe.
- **Numérico:** força avaliação numérica, quadratura ou busca de raízes.

| Operação | Digite em Expressão | Campos extras | Exemplo |
| --- | --- | --- | --- |
| `=` Avaliar | Qualquer expressão ou LaTeX | Variável não usada | `2^10 + sqrt(9)` → `1027` |
| `Simplificar` | Expressão para simplificar | Variável | `(x^2 - 1)/(x - 1)` → `x + 1` |
| `d/dx` Derivada | Função da variável | Variável, ordem 1–4 | `x^3 + 2x` → `3x^2 + 2` |
| `∫ dx` Integral | Integrando indefinido | Variável | `x^2` → `x^3/3` |
| `∫ₐᵇ` Definida | Integrando | Variável, De, Até, Método | `sin(x)`, 0 a `pi` → `2` |
| `f′(at)` Derivada no ponto | Função | Variável, Em, ordem 0–6 | `x^3`, Em `1` → `3` |
| `lim` Limite | Função | Variável, Em, Método | `sin(x)/x`, Em `0` → `1` |
| `Taylor` | Função | Variável, Em, ordem 1–24 | `sin(x)`, Em `0`, ordem `9` |
| `Resolver` | Polinômio ou expressão de equação | Variável, Palpite/Em, colchete De/Até, Método | `x^2 - 3x + 2` → raízes `1, 2` |
| `EDO` | Apenas o lado direito `f(x, y)`, não `y' = ...` | `x₀`, `y₀`, `x₁`, método | `y` de `x₀=0`, `y₀=1` até `x₁=1` → `e` |
| `Monte Carlo` | Integrando | Variável, De, Até, Amostras, Semente | `e^(-x^2)` em `[0, 2]` |

Observações:

- **`d/dx` e `Taylor`** retornam texto/fração exata e uma prévia LaTeX quando disponível.
- **Integrais definidas** usam antiderivadas simbólicas no modo Simbólico; em Automático/Numérico usam quadratura de Simpson adaptativa, com quadratura imprópria para limites infinitos (`inf`/`-inf`).
- **`Resolver`** encontra todas as raízes de polinômios no plano complexo quando possível. Equações não polinomiais usam Newton a partir do palpite, recorrendo à bisseção no colchete `[De, Até]`; Numérico pula o caminho simbólico de raízes. Garanta que o colchete mude de sinal para a bisseção.
- **`EDO`** oferece os métodos Euler, Ponto médio, Heun, Runge–Kutta 4 e Dormand–Prince 45 (`RK45`). RK45 adapta seu passo; Euler, Ponto médio, Heun e RK4 usam uma grade fixa de integração de 400 passos. A curva solução é plotada abaixo do resultado.
- **`Monte Carlo`** informa uma estimativa com erro padrão e traço de convergência, usando a contagem de amostras e a semente escolhidas.
- **`Inserir resultado`** coloca o resultado na nota/tela atual como matemática LaTeX editável. A fórmula inserida usa a entrada original e o resultado.
- Se um limite ou integral não estabilizar/convergir, um erro em linha explica o motivo; tente alternar entre Simbólico e Numérico ou mudar os limites.

## Aba Gráfico 2D

Escolha o modo primeiro; cada modo tem sua própria lista de entradas e exemplos. Até seis curvas podem ser mostradas por família.

| Modo | Digite | Variáveis | Exemplos |
| --- | --- | --- | --- |
| Cartesiano | Apenas o lado direito `f(x)`; plotado como `y = f(x)` | `x` | `sin(x)`, `x^2 - 2`, `e^(-x^2)` |
| Polar | Apenas o lado direito `r(θ)` | `theta` (também `t` quando não está animando) | `2*cos(3*theta)`, `1 + cos(theta)`; ajuste **Voltas** para espirais |
| Paramétrico | Campos separados `x(t)` e `y(t)` | `t` | `cos(t)` / `sin(t)`; `cos(3t)` / `sin(2t)` |
| Implícito | Apenas o lado esquerdo `f(x, y)`; plotado como `f(x,y) = 0` | `x`, `y` | `x^2 + y^2 - 4`, `x^2 - y^2 - 1` |
| Complexo | Expressão `f(z)` no plano complexo | `z` (real/imaginário fornecidos automaticamente) | `z^2`, `exp(z)`; o matiz mostra a fase e o brilho, o módulo |

Controles e estilo:

- Adicione ou remova curvas/entradas; cada entrada tem um olho de visibilidade, um ponto de cor e uma seção de domínio opcional. O cartão **Domínio** global define a janela visível x/y. Domínios de entrada podem restringir curvas individuais.
- Arraste para mover e faça pinça para zoom. **Redefinir** restaura a janela padrão; **Grade** alterna a grade.
- **Inserir gráfico** exporta a vista atual como PNG. Quando a animação está ativada e tem um intervalo válido, **Inserir animação** exporta uma tira com selo de reprodução.
- Para curvas polares/implícitas, um domínio restringe a amostragem de θ ou x/y. Para curvas paramétricas, o domínio controla o intervalo de `t`.
- Gráficos complexos usam coloração por domínio: matiz = argumento `arg f(z)`, brilho = módulo `|f(z)|`; a legenda mostra a chave de fase.
- **Animação** adiciona um parâmetro compartilhado `t` com intervalo mín/máx, contagem de passos, reproduzir/pausar e **Compartilhar t** opcional (em curvas paramétricas, onde a curva cresce ao longo de t).

## Aba Gráfico 3D

| Modo | Digite | Variáveis | Exemplo |
| --- | --- | --- | --- |
| Cartesiano | `f(x, y)` (plotado como `z = f(x,y)`) | `x`, `y` | `sin(x)*cos(y)`, `x^2 - y^2` |
| Cilíndrico | Raio `r(θ, z)` | `theta`, `z` (também `th`) | `1 + 0.2*sin(4*theta)` |
| Esférico | Expressão de raio `r(θ, φ)` | `theta`, `phi` (também `th`, `ph`) | `1 + 0.3*sin(3*theta)*cos(2*phi)` |
| Paramétrico | Campos separados `x(u,v)`, `y(u,v)`, `z(u,v)` | `u`, `v` (e `t` quando a animação está ativa) | Toro: `(2+cos(v))*cos(u)`, `(2+cos(v))*sin(u)`, `sin(v)` |
| Implícito | Apenas a expressão `f(x, y, z)`; plotado como `= 0` | `x`, `y`, `z` | `x^2 + y^2 + z^2 - 1` |
| Superfície complexa | `f(z)`, `z = x + iy` | `z` | `z^2`; escolha Real, Imaginário, Módulo ou Argumento |

Controles:

- Orbitar com arraste de um dedo; a pinça dá zoom na câmera quando **Bloquear domínio** está ligado. Desative Bloquear domínio para que o zoom altere a caixa amostrada.
- **Domínio** define mín/máx e centro explícitos de x/y/z (`cx`, `cy`, `cz`) para todos os modos. **Resolução** (14–72) controla a densidade da malha e o custo de renderização.
- Cada superfície/entrada tem visibilidade, cor, remover, adicionar e domínios `u`/`v` ou de parâmetro por superfície quando disponíveis.
- **Grade** alterna a grade de referência. Rampas de cor de altura/valor ajudam a distinguir picos e vales; a legenda as identifica.
- **Animação** adiciona o tempo `t` e suporta **Inserir quadro atual** ou **Inserir animação**. No modo paramétrico, **Compartilhar t** faz a superfície varrer ao longo de `t`.
- **Inserir gráfico** salva um PNG; **Inserir animação** cria uma tira de animação reproduzível cujo selo restaura a configuração.

## Aba Campos

Campos desenham uma grade inteira de valores ou setas, não uma única curva.

| Modo | Campos a digitar | Variáveis | Exemplo |
| --- | --- | --- | --- |
| Escalar 2D | Uma expressão `f(x, y)` | `x`, `y` | `sin(x)*cos(y)` |
| Vetorial 2D | Duas expressões `P(x,y)`, `Q(x,y)` | `x`, `y` | `-y`, `x` para rotação |
| Escalar 3D | Uma expressão `f(x, y, z)` | `x`, `y`, `z` | `x^2 + y^2 - z^2` |
| Vetorial 3D | Três expressões `P`, `Q`, `R` | `x`, `y`, `z` | `-y`, `x`, `0` |

- **Região:** `x ±`, `y ±`, `z ±` definem a meia-largura em torno do centro (`cx`, `cy`, `cz`). **Densidade** controla o espaçamento de setas/grade. Para escalar 3D, **Nível** seleciona a fatia de isosuperfície; **Mapa de cores** escolhe Jet ou outra paleta; **Colorir por valor** permite que setas vetoriais usem módulos em vez de cores por campo.
- **No caminho:** alterna a exibição do campo de uma grade completa para amostragem apenas ao longo de uma curva ou superfície. Em 2D, informe `x(s)`, `y(s)` e um intervalo `s`; em 3D, informe `x(u,v)`, `y(u,v)`, `z(u,v)` e um intervalo `u,v`. O campo é então desenhado como uma polilinha/caminho colorido ou fita de setas nesse caminho.
- **Sonda:** informe `x₀`, `y₀`, `z₀`; a leitura mostra o valor ou vetor do campo nesse ponto. Isso também é incluído nas imagens exportadas.
- **Inserir gráfico** / **Inserir animação** exportam a vista do campo ou animação temporal como dados PNG para a nota/tela.

## Aba Cálculo

Esta aba reúne seis ferramentas numéricas (os resultados são numéricos, com valores, detalhes de erro/iterações e um gráfico quando pontos estão disponíveis):

- **Derivada:** diferença central de alta ordem 0–12 em um ponto; ordem 0 amostra `f` em si.
- **Integral:** integral definida usando **Simpson adaptativo**, **Gauss–Legendre** ou **Romberg**; informa valor, erro estimado e contagem de avaliações.
- **EDO:** resolve `dy/dx = f(x, y)` em `[x₀, x₁]` com contagem de passos escolhida e **Euler**, **Ponto médio**, **Heun**, **RK4** ou **Dormand–Prince 45**; plota a trajetória.
- **Raiz:** encontra uma raiz com **Bisseção** em `[esquerda, direita]`, **Newton** a partir de um palpite ou **Secante**; informa raiz, iterações e resíduo. A bisseção precisa de uma mudança de sinal.
- **Limite:** amostra ambos os lados do alvo e informa um limite bilateral estável quando existe.
- **Série:** soma `a(n)` de `from` a `to` e plota somas parciais acumuladas; intervalos grandes são amostrados para o gráfico.

Cada ferramenta tem sua própria expressão, variável e campos numéricos; troque de ferramenta pelo seletor no topo. Erros como mudança de sinal ausente ou resultado não finito aparecem em linha.

## Aba Laboratório de dados

O Laboratório de dados transforma tabelas em gráficos e ajustes. Aceita dados numéricos colados como CSV/TSV/texto, importados de uma tabela da nota por seleção ou editados ponto a ponto.

### Formatos de importação

- **Pares de colunas:** um ponto por linha como `x y` (ou separado por vírgula/ponto e vírgula/tabulação); cada duas colunas se tornam uma série separada.
- **`x y [xerr] [yerr]`:** uma série por tabela; duas colunas significam x/y, três significam x/y/erro-y, quatro significam x/y/erro-x/erro-y.
- **Layout de tabela:** as colunas são interpretadas pela largura: 2 = x,y; 3 = x,y,erro-y; 4 = x,y,erro-x,erro-y; caso contrário, pares consecutivos.
- Use **Substituir todas as séries** para começar do zero, ou acrescente para adicionar conjuntos de dados. Linhas em branco e células não numéricas são puladas.

### Plotagem, ajuste e apresentação

- Cada série tem cor, visibilidade, estilo de linha (Sólido/Tracejado/Pontilhado/Desligado), marcadores de ponto, barras de erro x/y, preenchimento opcional sob a curva, spline suave e uma contagem de tangentes.
- **Ajuste:** Desligado, Linear, Polinomial (grau), Exponencial, Logarítmico, Lei de potência ou Gaussiano. Ajustes mostram sua equação e R² ponderado; barras de erro y atuam como pesos quando presentes. Ajustes Exponencial/Potência/Logarítmico pulam pontos não positivos onde a transformação é indefinida.
- **Suavização:** Desligada, Média móvel ou Mediana com um tamanho de janela (janelas ímpares 3–101).
- **Títulos:** título do gráfico, rótulo x, rótulo y e paleta (Studio, Tableau, Pastel, Neon).
- **Escalas e marcações:** escala x/y Linear, Log10 ou Potência (com expoente personalizado), alvo de marcações, grade e domínio de ajuste automático. Tangentes podem ser desenhadas até uma contagem escolhida dentro de um intervalo, ou em toda a faixa de dados quando vazio.
- **Inserir gráfico** exporta o gráfico completo como PNG; legenda, rótulos dos eixos, título, ajuste, barras de erro e tangentes são renderizados pelo mesmo pipeline.

## Aba Matriz

A aba Matriz é uma calculadora completa de matrizes complexas com qualquer número de matrizes nomeadas.

### Gerenciando matrizes

- Matrizes são criadas automaticamente com nomes padrão (`A`, `B`, …) e podem ser renomeadas. Selecione uma entrada de matriz para editar células em uma grade; use steppers de linha/coluna para adicionar/remover linhas e colunas e os menus de linha/coluna para permutá-las/reordená-las.
- Edições de células aceitam números simples, valores complexos (`2+3i`), frações (`1/2`), expressões e símbolos; entrada inválida é informada no momento da avaliação.
- **Importar:** cole/importe linhas CSV/TSV, ou envie uma tabela nativa/de fluxo da nota (**Enviar tabela para Matriz**). Se a tabela contiver células manuscritas, o Polars as lê em valores numéricos primeiro. Vetores mantêm a orientação de linha/coluna.
- **Exibição em frações:** alterna saída decimal versus fração exata; `fractions` também é um argumento de ferramenta.
- Matrizes e seu snapshot são isolados por nota/espaço principal ou por instância do Math Studio.

### Sintaxe de expressões e operações

A linha de expressão aceita álgebra de matrizes com precedência e parênteses usuais. Exemplos: `A^3 + B - C*(D+E^9)`, `A*B`, `transpose(A)`, `2*A - 3*B`.

| Operação | Sintaxe | Observações |
| --- | --- | --- |
| Aritmética | `+`, `-`, `*`, `/`, potências inteiras `A^n` | Multiplicação de matrizes é `*`; combinações escalar/matriz seguem regras de matriz; divisão usa inversa quando válida. |
| Determinante / inversa | `det(A)`, `inv(A)` | Matrizes singulares informam um erro. |
| Estrutura | `transpose(A)`, `rank(A)`, `trace(A)`, `rref(A)`, `ref(A)`, `adj(A)`, `cofactor`, `minor` | Funciona com entradas complexas. |
| Característica | `charpoly(A)`, `eigenvalues(A)`, `eigenvectors(A)`, `eigen(A)` | Resultados de autovalores retornam valores/pacotes estruturados conforme apropriado. |
| Fatorações | `lu(A)`, `qr(A)`, `chol(A)`, `SVD(A)`/`SDV(A)`, `singularValues(A)`, `svdU(A)`, `svdS(A)`, `svdVh(A)` | Resultados de várias partes são exibidos como cartões/partes de pacote rotulados e podem ser colocados individualmente ou juntos. |
| Funções de matriz | `exp(A,n)` (série de Taylor), `solve(A,b)`, `pinv(A)` | Erros de forma/posto são informados em linha. |
| Construtores | `diag(...)`, `identity(n)`, `zeros(r,c)`, `ones(r,c)`, permutas | Úteis em expressões sem criar grades manualmente. |
| Auxiliares de vetor | `dot(u,v)`, `norm(v)` | Orientação de linha/coluna preservada. |
| Literais/importação | Células de matriz, CSV/TSV, integração de tabela | Valores são avaliados com aritmética complexa e modo de ângulo. |

A avaliação roda fora da thread principal (`state.busy`); erros aparecem abaixo do campo de expressão e deixam o último resultado selecionável.

### Colocando resultados de Matriz

Após avaliar (ou fornecer `expression`/`fractions`/`part`), escolha **Inserir resultado**:

- Uma **matriz** se torna uma ou mais células `TableItem` nativas (estilo de tabela numérica alinhada à direita) na nota/tela ativa.
- Um **escalar** (por exemplo, `det(A)`, `rank(A)`, `trace(A)`) se torna um item de número/texto editável.
- Um **pacote** (LU, SVD, autovalores, QR etc.) se torna partes nativas rotuladas: `L`, `U`, `U`/`Σ`/`V` etc. empilhadas como uma única seleção. Use o argumento opcional `part` para colocar uma única parte rotulada.
- O posicionamento usa `MatrixOutputFormat` para construir layouts dentro da página/tela visível (frações máximas de largura/altura) e seleciona os itens colocados para que possam ser arrastados imediatamente. A mesma ação está disponível ao LLM como `math_matrix_insert_result`.

## Aba Python

A aba Python é um notebook completo no estilo Jupyter sob demanda integrado ao Math Studio. Abrir o painel registra a sessão e restaura arquivos de sandbox, mas **não inicia o mecanismo**; pressione **Iniciar mecanismo** (ou deixe uma ferramenta Python de VLM aprovada executar) para iniciar o CPython. Ele oferece células de código e Markdown, saídas ricas (stdout/stderr, LaTeX, tabelas, imagens Matplotlib/Pillow), arquivos de sandbox, o gerenciador de pacotes curado, inspetor de variáveis, Gerenciador de Computação e ações **Colocar** que inserem Markdown/texto/matemática/tabelas/imagens como objetos nativos de nota/tela. Cada nota e cada instância tem seu próprio namespace/sessão/sandbox isolados. Detalhes completos, pacotes integrados, limites e limites de segurança estão em [Notebook Python](python-notebook.md).

## Aba Simbólico

Informe uma expressão, uma variável (padrão `x`), um ponto **Em** opcional e uma **ordem**, depois pressione um botão:

- **d/dx** — primeira derivada simbólica em relação à variável.
- **d²/dx²** — segunda derivada simbólica.
- **∫ dx** — integral indefinida simbólica; mostra um erro se nenhuma forma fechada elementar for encontrada.
- **Simplificar** / **Expandir** — reescrevem a expressão algebricamente.
- **Taylor** — polinômio de Taylor em torno de `Em` até a ordem 1–24.
- **Resolver** — raízes de polinômios no plano complexo; exige um polinômio na variável.
- **Limite** — limite simbólico quando a variável se aproxima de `Em`, com fallback numérico.

Os resultados incluem texto exato/fração, uma linha de detalhe e LaTeX quando disponível. A região **LaTeX** é texto selecionável para colar; as ações de inserção de gráficos/Solver/Simbólico colocam objetos editáveis na nota.

## Aba Unidades

- **Categorias:** Comprimento, Massa, Tempo, Temperatura, Corrente elétrica, Quantidade de substância, Intensidade luminosa, Ângulo, Área, Volume, Velocidade, Aceleração, Força, Energia, Potência, Pressão, Frequência, Carga, Tensão, Capacitância, Resistência, Condutância, Fluxo magnético, Densidade de fluxo magnético, Indutância, Radioatividade, Dose absorvida, Dose equivalente, Atividade catalítica, Dados, Densidade, Viscosidade dinâmica, Viscosidade cinemática, Número de onda.
- **Conversor:** informe um valor ou expressão, escolha uma categoria e unidades De/Para, opcionalmente toque em **Inverter** e leia **Convertido**. Conversões de temperatura incluem deslocamentos afins (°C/°F/K).
- **Equivalentes:** mostra o mesmo valor em cada unidade da categoria como uma tabela.
- **Usar na Calculadora:** envia um valor real convertido de volta à Calculadora e o avalia, mudando para a aba Calculadora.
- Entrada inválida/não numérica mostra um aviso de leitura em vez de um resultado.

## Aba Referência

Pesquise o catálogo integrado de funções e constantes. Os resultados são atualizados enquanto você digita e correspondem a nomes, aliases, sintaxe e descrições; chips de categoria restringem a lista. Toque em uma função/constante para colocá-la na Calculadora (no cursor quando aberta pelo botão **Referência** da Calculadora; caso contrário, substituindo a expressão ativa).

- **Categorias de funções:** Elementares, Aleatórias, Números complexos, Trigonometria, Funções especiais, Bessel e Airy, Elípticas e ortogonais, Harmônicos esféricos, Teoria dos números, Ondas e formas.
- **Constantes:** `pi`, `tau`, `e`, `i`, `phi`, `gamma_e`, `inf`, `nan`, além de constantes físicas `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, `sigma_sb` e aliases comuns.
- **Destaques selecionados:** `abs`, `sign`, `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod`, `hypot`, `clamp`, `rand`, `randint`, `randn`, `randseed`, `sqrt`, `cbrt`, `root`, `exp`, `ln`, `log`, `log2`, `logn`, `sinc`, `re`, `im`, `arg`, `conj`, trig/hiperbólicas completas e inversas, `gamma`, `beta`, `factorial`, `binomial`, `erf`/`erfc`/`erfi`, Fresnel, zeta, polilog, Lambert W, AGM, Bernoulli, gama/beta incompletas, hipergeométrica, Bessel J/Y/I/K, Airy Ai/Bi, elípticas K/E/Pi, Legendre/Legendre associado/Hermite/Laguerre/Chebyshev, harmônicos esféricos, `gcd`, `lcm`, `isprime`, `prime`, `totient`, `mobius`, `sigma`, `fib`, `partitions` e ondas/formas.

## Teclado matemático

O **teclado matemático** na tela aparece ao editar fórmulas inline em texto contínuo e dentro da entrada do Solver/Simbólico. Ele tem:

- Um bloco fixo de números/operadores com dígitos, operadores, `x`, `y` e parênteses.
- Páginas de funções com frações, potências, índices, raízes quadrada/cúbica/enésima, valor absoluto, modelos de derivada/integral, somatórios/produtos, limites, infinito, setas, trig/log/exp, `π`, `e`, símbolos de comparação, letras gregas e `Δ`.
- Uma página de letras **ABC** com A–Z, a–z, gregas maiúsculas/minúsculas, `∂` e `∇`.
- Pontos de página deslizáveis e controles para limpar/fechar, backspace, cursor esquerda/direita, **espaço** e **Enter**. `#` marca onde o cursor cai dentro de um modelo, e o texto selecionado é envolvido/substituído quando um modelo é inserido.
- **Enter** executa a operação atual do Solver/Simbólico ou finaliza a fórmula; **C** limpa a entrada em foco ou fecha o teclado inline do texto.

## Animações, snapshots e instâncias do Math Studio

- **Animação:** Gráfico 2D, Gráfico 3D e Campos compartilham um parâmetro de tempo `t` com intervalo mín/máx, contagem de passos, reproduzir/pausar e **Compartilhar t** opcional. Em modos paramétricos, Compartilhar t varre a curva/superfície ao longo de `t`; caso contrário, `t` fica disponível como variável na expressão. Inserir animação cria uma tira de imagens com selo de reprodução; tocar no selo reabre o estúdio com a configuração restaurada e a reproduz.
- **Inserções estáticas** criam imagens PNG na nota/tela. A vista atual (incluindo legenda, eixos, ajuste e leitura da sonda quando aplicável) determina a imagem exportada.
- **Snapshot do espaço principal:** a nota mantém seu espaço de trabalho principal do Math Studio no JSON `math_studio` no documento (`Document.mathStudioJson` / `InfiniteDocument.mathStudioJson`). Isso cobre todas as abas: entrada/resultado/variáveis/histórico da calculadora, campos/resultado do Solver, gráficos 2D/3D, Campos, Cálculo, séries/ajuste do Laboratório de dados, entradas/entrada/modo de fração de Matriz, estado do Python, Simbólico, Unidades e a aba selecionada.
- **Instância do Math Studio:** um selo de calculadora arredondado móvel de 48 px separado, criado em **Inserir → Instância do Math Studio**. Cada instância armazena seu próprio snapshot privado completo (`studioJson`) dentro de seu item de documento (`math_instance` / `math_json`) e tem seu próprio `workspaceKey` usado para isolar seu kernel/sandbox Python. Várias instâncias podem coexistir em uma nota/tela. Não é redimensionável por alças de objeto; toque nela para abrir seu espaço de trabalho, ou use renomear/editar/recolorir no menu de seleção. Excluir o selo fecha seu estúdio aberto e remove seu espaço de trabalho armazenado.
- **Isolamento e restauração:** uma instância totalmente nova começa com padrões frescos e nunca herda o espaço de trabalho principal da nota nem os dados de outra instância. Abrir o Math Studio ou qualquer instância restaura o snapshot salvo e qualquer animação/solicitação pendente de forma síncrona antes da primeira composição, para que o painel salvo nunca pisque primeiro a Calculadora. Snapshots de instâncias do Math Studio, incluindo células/saídas/variáveis/arquivos de sandbox de Matriz e Python, persistem com o arquivo de nota/tela, exportações, cópias, sincronização e cofres.
- **Automação LLM/VLM:** o chatbot pode criar/listar/apontar instâncias e executar cada aba do Math Studio por meio de ferramentas condicionadas por política. Por padrão, seu trabalho no Math Studio cria um novo botão de instância com nome descritivo e persiste cálculos/gráficos/matrizes/Python nessa instância; consulte [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md).

## Exemplos resolvidos

| Objetivo | Passos |
| --- | --- |
| Resolver `x² − 3x + 2 = 0` exatamente | **Solver** → operação `Resolver` → expressão `x^2 - 3x + 2` → variável `x` → **Calcular**. As raízes aparecem como `1` e `2`. |
| Encontrar a derivada de `sin(x)·e^x` em `x = 0` | **Solver** → `d/dx` ou `f′(at)`. Para derivada exata use `d/dx` com variável `x`; para um valor numérico use `f′(at)`, Em `0`, ordem `1` (com Automático/Numérico). |
| Avaliar uma integral exatamente | **Solver** → `∫ₐᵇ` → expressão `x^2`, De `0`, Até `1`, Método **Simbólico** → resultado `1/3` (ou `0.333333…` em Numérico). |
| Aproximar uma integral imprópria | **Solver** → `∫ₐᵇ` → expressão `e^(-x^2)`, De `-inf`, Até `inf`, Método **Numérico** → aproximadamente `1.7724538509` (`√π`). |
| Plotar um círculo implicitamente | **Gráfico 2D** → modo **Implícito** → digite `x^2 + y^2 - 9` → ajuste o domínio x/y para caber em `-4..4` → **Inserir gráfico**. |
| Plotar uma rosa polar | **Gráfico 2D** → modo **Polar** → expressão `2*cos(3*theta)` → ajuste **Voltas** para `2` ou mais → **Inserir gráfico**. |
| Plotar uma superfície | **Gráfico 3D** → **Cartesiano** → digite `sin(x)*cos(y)` → ajuste o domínio `x,y` para `-5..5` → gire/dê zoom → **Inserir gráfico**. |
| Integrar `y' = y`, `y(0)=1` até `x=1` | **Solver** → operação **EDO** → expressão `y` (apenas o lado direito) → `x₀=0`, `y₀=1`, `x₁=1`, método `RK45` → **Calcular**. O resultado é aproximadamente `e`; o gráfico mostra a curva. |
| Converter `100 km/h` em `m/s` | **Unidades** → escolha **Velocidade** → De `km/h`, Para `m/s`, Valor `100` → **Convertido**; toque em **Usar na Calculadora** para voltar com `27.777…`. |
| Ajustar uma reta aos dados | **Laboratório de dados** → **Colar** linhas `x,y` ou selecione uma tabela e envie ao Laboratório de dados → escolha ajuste **Linear**, ajuste rótulos/escala → **Inserir gráfico**. |
| Explorar uma função complexa | **Gráfico 2D** → **Complexo** → `exp(z)` ou `z^2`; o matiz é a fase, o brilho é o módulo. |
| Calcular um determinante e uma inversa | **Matriz** → adicione/edite `A` ou importe uma tabela → avalie `det(A)` ou `inv(A)` → **Inserir resultado** coloca uma tabela/número nativo na nota/tela. |
| Decompor uma matriz em partes rotuladas | **Matriz** → avalie `SVD(A)` ou `lu(A)` → **Inserir resultado** coloca todas as partes rotuladas juntas; use `part="U"`/`"Σ"`/`"L"` para uma parte. |
| Plotar com Python | **Python** → **Iniciar mecanismo** → execute código Matplotlib → **Colocar** a saída de imagem (ou peça ao chatbot para executar `math_python_run_cell` com `place_image=true`). Apenas o mecanismo inicia sob demanda. |
| Manter projetos separados | Crie uma **instância do Math Studio** nomeada (ou peça uma ao LLM), faça todo o trabalho dentro dela e deixe o espaço de trabalho principal da nota intocado. Copie/exporte a nota e o snapshot da instância viaja no item. |
| Inserir uma nota-calculadora reutilizável | **Inserir → Instância do Math Studio**, toque no ícone, monte o espaço de trabalho; copie o arquivo da nota/tela e ambos carregam seus próprios dados de instância. |

## Erros comuns e correções

- **“Unknown symbol x”** — na Calculadora, variáveis precisam ser atribuídas primeiro (`x = 3`); no Solver/gráficos, o nome da variável deve corresponder ao campo (padrão `x`). Verifique se seu modo usa `theta`, `t`, `u`, `v` ou `z`.
- **Resultado trigonométrico errado** — confira o chip RAD/DEG da Calculadora. Gráficos e Solver esperam radianos; converta graus com `x*pi/180`.
- **`%` dá um pequeno número inteiro** — `%` é módulo/resto. Para porcentagem, divida por 100.
- **“No elementary antiderivative”** — use `∫ₐᵇ` com Numérico ou Automático em vez de `∫ dx` indefinida.
- **“Not a polynomial” em Resolver** — equações transcendentes precisam do modo Numérico, de um bom Palpite ou de um colchete com mudança de sinal para bisseção.
- **Gráficos em branco** — verifique se as expressões não estão em branco, se as variáveis usam os nomes corretos, se o domínio visível cobre a região interessante e se expressões log/raiz são reais nesse intervalo.
- **Lacunas complexas em gráficos reais** — isso é intencional; `sqrt(x)` e `ln(x)` não têm valores reais no lado negativo. Use o modo Complexo para inspecionar valores complexos.
- **LaTeX não reconhecido** — cole comandos LaTeX simples como `\frac{a}{b}`, `\sqrt{x}`, `\int_{0}^{1} x^2 dx`, ou use o teclado matemático; remova Markdown/crases invertidas ao redor se estiver mal interpretado.
- **Inserir resultado desativado** — execute a operação com sucesso primeiro; a aba Calculadora em si não tem botão de inserir na interface, e resultados vazios/com falha não podem ser inseridos. Use Avaliar no Solver, Colocar em Matriz/Python ou a ferramenta de LLM.
- **Erro de matriz** — verifique dimensões para `*`, matrizes quadradas para `det`/`inv`/`lu`/`qr`/`chol`/`eigen*`/SVD (ou `pinv` para retangulares) e a contagem de linhas do lado direito para `solve(A,b)`. Matrizes singulares rejeitam inversa/solve.
- **Linhas de matriz sobrescritas/truncadas** — a edição de células respeita as dimensões da matriz; use steppers de linha/coluna ou reimporte CSV/tabela. A exibição em frações pode mostrar racionais exatos enquanto os cálculos continuam compatíveis com complexos.
- **Mecanismo Python desligado / sem saída** — abrir a aba não inicia o Python. Pressione **Iniciar mecanismo**; verifique o estado/RAM do Gerenciador de Computação e o cartão de erro. Saídas Python só aparecem depois que uma célula executa; importações de pacotes Python puros podem exigir instalação por Pacotes, e `PermissionError` significa que um caminho escapou do sandbox (use caminhos relativos/importe por Arquivos do sandbox).
- **Colocação Python desativada** — alguns tipos de saída (texto/imagem vazios/célula com falha) não têm nada para colocar; garanta que a célula produziu uma saída não vazia e que existe uma página/tela ativa.
- **Painel salvo pisca a Calculadora** — corrigido em builds atuais pela restauração síncrona antes do primeiro quadro; se isso ocorrer, atualize.
- **Instância ausente após reiniciar ou nomes duplicados** — excluir o selo remove seu espaço de trabalho; nomes são escolhidos pelo usuário/modelo e podem se repetir, então use seleção/renomear para distinguir. IDs de espaço de trabalho retornados pelo LLM são por processo; peça a ele para listar instâncias após reiniciar o aplicativo.

## Páginas relacionadas

- [Estudo, OCR, caligrafia e IA](study-ai.md) — reconhecimento de caligrafia e recursos de IA que podem enviar fórmulas para cá.
- [Tabelas e dados](tables-and-data.md) — criação de tabelas, OCR, integração com Matriz/Laboratório de dados, estilo sólido e alinhamento numérico.
- [Notebook Python](python-notebook.md) — mecanismo, células, saídas, pacotes, sandbox e limites.
- [Chat com LLM e ferramentas de VLM do Math Studio](llm-and-vlm-tools.md) — catálogo de ferramentas seguras, políticas, instâncias nomeadas e fluxos de chat.
- [Notas, desenho e páginas](notes-and-drawing.md) — como matemática editável e imagens de gráfico se comportam em páginas e telas.
- [Referência de Configurações](preferences.md) — aparência, toque e padrões que afetam notas e telas.
