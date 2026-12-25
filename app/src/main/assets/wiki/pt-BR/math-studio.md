# Math Studio e Calculadora

O Math Studio é o espaço matemático em tela cheia do Polars. Ele reúne calculadora científica e de números complexos, álgebra simbólica, cálculo numérico, gráficos 2D e 3D, campos vetoriais e escalares, laboratório de dados, conversão de unidades e uma referência pesquisável de fórmulas. Cada nota ou tela guarda seu próprio espaço de trabalho salvo, e os resultados podem ser inseridos de volta como matemática editável ou como imagens.

A mesma linguagem de expressões é usada em todas as abas. Depois de entender a sintaxe da calculadora abaixo, ela funciona no Solver, nos gráficos e no Laboratório de dados.

## Início rápido

1. Abra o **Math Studio** pelo botão `ƒ` da barra de ferramentas de uma nota ou tela. A aba Calculadora abre primeiro.
2. Digite `2 + 3 * 4` e toque em **Calcular**. O resultado é `14`. O resultado substitui a entrada para que um operador continue a partir dele.
3. Limpe e digite `x = 3`, depois toque em **Calcular**. Em seguida digite `x^2 + 2x + 1`: a multiplicação implícita dá `16`.
4. Experimente `sqrt(-1)` (mostra `i`), `exp(i*pi)` (mostra `-1`) e `sin(pi/2)` (mostra `1` em RAD).
5. Abra **Solver** para formas exatas, derivadas, integrais, limites, raízes ou EDOs. Use **Inserir resultado** ali para colocar uma fórmula na nota.
6. Abra **Gráfico 2D** e digite `sin(x)` ou `x^2 - 2`; use **Inserir gráfico** para colocar um PNG na página.
7. Toque no botão voltar para fechar o estúdio. O espaço de trabalho é salvo na nota; ao reabrir, restaura entrada e histórico da calculadora, variáveis, gráficos, escolhas do Solver, campos, dados, unidades e entradas simbólicas.

## Entrar, sair e inserir o trabalho

- **Pela barra de ferramentas:** toque em `ƒ` na barra de uma nota com páginas ou de uma tela infinita.
- **Pela seleção:** selecione uma equação, expressão ou tabela e escolha um destino do Math Studio no menu de seleção. Tabelas/CSV vão para o Laboratório de dados; equações `y = …`/`f(x) = …` vão para 2D Cartesiano; `r = …` vai para Polar; equações com `x`/`y` vão para 2D Implícito; `z = …` vai para 3D Cartesiano; outras expressões vão para Solver/Simbólico.
- **Instância do Math Studio:** **Inserir → Instância do Math Studio** coloca um ícone móvel na página ou tela. O espaço de trabalho pertence àquela instância e fica separado do espaço principal da nota. Várias instâncias podem existir ao mesmo tempo; excluir o ícone fecha o estúdio dele.
- **Fechar e salvar:** a seta voltar grava o espaço de trabalho na nota e retorna à página. Um salvamento automático com pequeno atraso roda enquanto o estúdio está aberto, então até um fechamento inesperado preserva o trabalho.
- **Inserir do Solver ou Simbólico:** depois de calcular, toque em **Inserir resultado** para colocar a fórmula como matemática editável na nota ou tela atual.
- **Inserir de gráficos ou campos:** toque em **Inserir gráfico** para um PNG, ou **Inserir animação** para inserir uma tira com selo de reprodução. Tocar no selo reabre o Math Studio com a mesma configuração restaurada e reproduzindo.
- **Observação sobre a Calculadora:** a aba Calculadora não tem botão Inserir. Para colocar uma fórmula numérica na nota, use Solver → `=` Avaliar → **Inserir resultado**, ou uma instância do Math Studio. Resultados da Calculadora também podem ser enviados para a aba **Unidades**.

## Sintaxe de expressões

### Números, operadores e precedência

| Sintaxe | Significado | Exemplos |
| --- | --- | --- |
| `+` `−` `*` `/` | Aritmética; use parênteses para mudar a precedência | `(2+3)*4 = 20` |
| `^` | Potência, associativa à direita | `2^3^2 = 2^(3^2) = 512`; `e^x` |
| `%` | **Resto/módulo, não porcentagem** | `17 % 5 = 2`; escreva porcentagem como `x/100` |
| `!` | Fatorial pós-fixado | `5! = 120`; `n!` funciona com variáveis |
| `2x`, `3(x+1)`, `2pi` | Multiplicação implícita | `2x` significa `2*x` |
| `−` unário | Negação; observe que `-2^2` é `-(2^2)` | `(-2)^2 = 4` |
| `<` `<=` `>` `>=` `=` `!=` | Comparações retornam 1 ou 0 | `2 < 3` retorna `1` |
| `and`, `or` | AND / OR lógico sobre valores não nulos | `1 and 0` retorna `0` |

Notação científica funciona: `1.5e-3` significa `0.0015`. Potências têm precedência sobre multiplicação, e `2^3^2` é lido da direita para a esquerda. Use parênteses sempre que houver dúvida.

### Nomes, constantes e variáveis

- Nomes começam com letra ou `_` e podem conter letras, dígitos e `_`. Maiúsculas/minúsculas são aceitas; nomes de funções e constantes são comparados sem diferenciar maiúsculas de minúsculas.
- Constantes integradas incluem `pi` (ou `π`), `tau`, `e`, `i` (ou `j`), `phi`, `gamma_e`, `inf`/`infinity`/`∞`, `nan` e constantes físicas como `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV` e `sigma_sb`.
- Na **Calculadora**, `nome = expressão` guarda o valor nessa variável. A variável salva aparece acima do campo e continua disponível até fechar o estúdio. Exemplo: `a = 2`, depois `b = a^2 + 1`, depois `sqrt(b)`.
- `ans` sempre contém o último valor calculado, inclusive valores complexos. Depois de avaliar, `ans` pode ser usado na próxima expressão.
- No **Solver**, gráficos e campos, os nomes das variáveis são definidos pela aba: `x` no 2D Cartesiano, `theta` no polar, `t` em paramétrico/animações, `x,y` no 3D Cartesiano e 2D Implícito, `x,y,z` em campos 3D, e `z`/`re`/`im` nos modos complexos.

### Funções e tarefas comuns

Chamadas de função usam parênteses, como `sin(x)`. Algumas funções unárias aceitam argumento sem parênteses (`sin x`, `sqrt 2`, `ln x`), mas parênteses são mais claros e evitam surpresas de precedência; em texto simples escreva `sin(x)^2`, não `sin^2(x)`.

| Tarefa | Sintaxe | Exemplo |
| --- | --- | --- |
| Raiz quadrada/cúbica/enésima | `sqrt(x)`, `cbrt(x)`, `root(x, n)` | `root(27, 3) = 3`; `sqrt(-1) = i` |
| Log natural/base 10/base b | `ln(x)`, `log(x)`, `log(x, b)` | `ln(e^2) = 2`; `log(1000) = 3` |
| Trigonométricas e inversas | `sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `atan2(y,x)` | `sin(pi/2) = 1` |
| Hiperbólicas | `sinh`, `cosh`, `tanh` e inversas | `sinh(0) = 0` |
| Auxiliares complexos | `re(z)`, `im(z)`, `arg(z)`, `conj(z)`, `abs(z)` | `abs(3+4i) = 5` |
| Arredondamento/combinação | `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod(a,b)`, `hypot(x,y)`, `clamp(x,lo,hi)` | `floor(2.7) = 2` |
| Aleatórias | `rand()`, `randint(a,b)`, `randn()`, `randseed(n)` | `randseed(42)` torna os próximos valores repetíveis |
| Funções especiais | `gamma`, `zeta`, `erf`, `factorial`, `binomial(n,k)`, Lambert W, Bessel, Airy, elípticas, polinômios ortogonais, teoria dos números | `gamma(5) = 24`; `zeta(2) ≈ 1.644934` |
| Ondas/formas | `heaviside`, `square`, `triangle`, `sawtooth`, `gauss(x,mu,sigma)`, `lorentzian`, `bump` | `gauss(x, 0, 1)` |

`log(100) = 2` e `ln(e) = 1` são as confusões mais comuns: `log` sozinho é base 10, enquanto `ln` é o logaritmo natural. Use `log(x, 2)` ou `log2(x)` para base 2.

### Somas, produtos e binders encadeados

`sum(variável, de, até, corpo)` soma um corpo durante um intervalo inteiro; `prod(...)` multiplica. Exemplos:

- `sum(n, 1, 10, n) = 55`
- `prod(k, 1, 4, k) = 24`
- `sum(n, 0, 10, x^n / n!)` aproxima `e^x`
- Forma encadeada: `sum(n, 0, 10)(x^n / n!)`, ou aninhada `sum(n,1,2)(prod(m,1,2)(n*m))`

A variável de índice é local à soma/produto e restaura o valor anterior depois.

### Ângulos, complexos e lacunas

- A Calculadora tem um botão **RAD/DEG**. Ele muda como `sin`, `cos`, `tan` e as inversas interpretam ângulos ali. Solver e gráficos avaliam ângulos em radianos; para representar graus num gráfico, converta explicitamente, por exemplo `sin(x*pi/180)`.
- Números complexos usam `i` (ou `j`). `sqrt(-1)` retorna `i`; `exp(i*pi)` retorna `-1`; `(2+3i)*(4-i) = 11+10i`.
- Gráficos reais deixam uma lacuna onde a expressão tem parte imaginária significativa ou é indefinida, em vez de desenhar uma curva enganosa. Por isso `sqrt(x)` começa em `x = 0` e `ln(x)` em `x > 0`.

## Aba Calculadora

### Guia da tela

- **Campo de expressão:** entrada grande em fonte monoespaçada. Digite diretamente ou use o teclado abaixo. Pressione Enter/Concluir ou **Calcular** para avaliar.
- **Campo de resultado:** depois de avaliar, a resposta formatada aparece no mesmo campo. Erros aparecem abaixo em vermelho.
- **Leitura de variáveis:** quando existem variáveis, seus nomes e valores aparecem acima do campo.
- **Botão DEG/RAD:** alterna radianos/graus para as funções trigonométricas.
- **Teclado:** dígitos, `.`, `+`, `−`, `×`, `÷`, parênteses, `=`, `C` (limpar), apagar, `Ans`, `π`, `e`, `i`, `%`, fatorial, potências, recíproco, raiz quadrada, funções trig/log/hiperbólicas, `rand()`, `randint(...)` e `randn()`.
- **Enviar para unidades:** quando a última resposta é um valor real finito, abre a aba Unidades já preenchida com esse valor.
- **Referência:** abre a aba Referência no modo de inserir no cursor, para que a função ou constante escolhida seja inserida na expressão atual.
- **Histórico:** em telas largas a coluna de histórico lista cálculos recentes; em telas estreitas fica disponível abaixo/ao lado da calculadora. Toque em um item para devolver a expressão à entrada. O histórico guarda até 60 itens, mais novos primeiro, e tem seu próprio controle **Limpar**. Só uma nova avaliação adiciona histórico; digitar não adiciona.

### Como a avaliação funciona

- **Encadear após `=`:** depois de uma resposta, digitar um operador como `+`, `−`, `*`, `/`, `^`, `%` ou `)` continua a partir da resposta exibida. Digitar um número ou nome novo começa uma expressão limpa.
- **Atribuições:** a entrada completa `nome = expressão` guarda o valor e define `ans`; nomes inválidos são tratados como expressão normal e geram erro.
- **Erros:** erro de sintaxe, símbolo desconhecido, divisão por zero/não finito ou número ilegível exibe um erro e mantém a resposta anterior. Corrija a entrada e avalie de novo.
- **Exibição complexa:** resultados reais aparecem normalmente; complexos aparecem como `a + bi`/`a − bi`. `ans` guarda o valor complexo completo mesmo que a exibição arredonde.

### Exemplos resolvidos

| Entrada | Resultado | O que mostra |
| --- | --- | --- |
| `2 + 3 * 4` | `14` | Multiplicação antes da adição |
| `(2 + 3) * 4` | `20` | Parênteses mudam a precedência |
| `2pi * 3` | `18.8495559…` | Multiplicação implícita e constantes |
| `2^3^2` | `512` | Potências associativas à direita |
| `17 % 5` | `2` | `%` é resto/módulo, não porcentagem |
| `5!` | `120` | Fatorial |
| `sqrt(-1)` | `i` | Raiz quadrada complexa |
| `(2 + 3i) * (4 - i)` | `11 + 10i` | Aritmética complexa com `i` |
| `exp(i*pi)` | `-1` | Identidade de Euler |
| `abs(3 + 4i)` | `5` | Módulo complexo |
| `x = 3`, depois `x^2 + 2x + 1` | `16` | Variável guardada e multiplicação implícita |
| `ans^2` após `sqrt(2)` | `2` | `ans` contém o resultado anterior |
| `sin(pi/2)` em RAD | `1` | Modo radianos |
| `sin(30)` em DEG | `0.5` | Modo graus |
| `log(1000)` / `ln(e^2)` | `3` / `2` | Base 10 versus log natural |
| `root(27, 3)` | `3` | Raiz enésima |
| `sum(n, 1, 100, n)` | `5050` | Somatório |
| `prod(k, 1, 5, k)` | `120` | Produtório |
| `\frac{1}{2} + \frac{1}{4}` | `0.75` | LaTeX colado ou digitado pelo teclado matemático |
| `\int_{0}^{1} x^2 dx` | `0.333333…` | Conversão de integral LaTeX |

## Aba Solver

O Solver aceita sintaxe comum da calculadora ou LaTeX (o teclado matemático e a inserção de manuscrito/LaTeX produzem LaTeX, convertido para a sintaxe do motor). Escolha uma **operação**, a **variável** (padrão `x`), os campos extras mostrados para a operação e, opcionalmente, um **método**:

- **Auto:** tenta simbólico primeiro e cai para numérico quando não há forma exata.
- **Simbólico:** exige resultado fechado/antiderivada/polinomial e informa erro quando não existe.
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
| `Resolver` | Polinômio ou expressão de equação | Variável, Palpite/Em, colchetes De/Até, Método | `x^2 - 3x + 2` → raízes `1, 2` |
| `EDO` | Apenas o lado direito `f(x, y)`, não `y' = ...` | `x₀`, `y₀`, `x₁`, método | `y` de `x₀=0`, `y₀=1` até `x₁=1` → `e` |
| `Monte Carlo` | Integrando | Variável, De, Até, Amostras, Semente | `e^(-x^2)` em `[0, 2]` |

Observações:

- **`d/dx` e `Taylor`** retornam texto/fração exata e prévia LaTeX quando disponível.
- **Integrais definidas** usam antiderivadas simbólicas no modo Simbólico; em Auto/Numérico usam quadratura de Simpson adaptativo, com quadratura imprópria para limites infinitos (`inf`/`-inf`).
- **`Resolver`** encontra todas as raízes de polinômio no plano complexo quando possível. Equações não polinomiais usam Newton a partir do palpite, com bisseção no colchete `[De, Até]` como reserva; Numérico ignora o caminho simbólico. Para bisseção, garanta mudança de sinal no intervalo.
- **`EDO`** oferece Euler, Ponto médio, Heun, Runge–Kutta 4 e Dormand–Prince 45 (`RK45`). RK45 adapta o passo; Euler, Ponto médio, Heun e RK4 usam grade fixa de 400 passos. A curva solução é plotada abaixo do resultado.
- **`Monte Carlo`** informa estimativa com erro padrão e traço de convergência, usando a contagem de amostras e a semente escolhidas.
- **`Inserir resultado`** coloca o resultado na nota/tela atual como matemática LaTeX editável. A fórmula inserida usa a entrada original e o resultado.
- Se um limite ou integral não estabilizar/convergir, um erro na tela explica o motivo; tente alternar entre Simbólico e Numérico ou mudar os limites.

## Aba Gráfico 2D

Escolha o modo primeiro; cada modo tem sua própria lista de entradas e exemplos. Até seis curvas podem aparecer por família.

| Modo | Digite | Variáveis | Exemplos |
| --- | --- | --- | --- |
| Cartesiano | Apenas o lado direito `f(x)`; desenhado como `y = f(x)` | `x` | `sin(x)`, `x^2 - 2`, `e^(-x^2)` |
| Polar | Apenas o lado direito `r(θ)` | `theta` (e `t` quando não há animação) | `2*cos(3*theta)`, `1 + cos(theta)`; ajuste **Voltas** para espirais |
| Paramétrico | Campos separados `x(t)` e `y(t)` | `t` | `cos(t)` / `sin(t)`; `cos(3t)` / `sin(2t)` |
| Implícito | Apenas o lado esquerdo `f(x, y)`; desenhado como `f(x,y) = 0` | `x`, `y` | `x^2 + y^2 - 4`, `x^2 - y^2 - 1` |
| Complexo | Expressão `f(z)` no plano complexo | `z` (parte real/imaginária fornecidas automaticamente) | `z^2`, `exp(z)`; matiz mostra a fase e brilho o módulo |

Controles e estilo:

- Adicione ou remova curvas/entradas; cada entrada tem olho de visibilidade, ponto de cor e seção opcional de domínio. O cartão **Domínio** global define a janela visível x/y. Domínios por entrada podem restringir curvas individuais.
- Arraste para mover e use pinça para zoom. **Redefinir** restaura a janela padrão; **Grade** alterna a grade.
- **Inserir gráfico** exporta a vista atual como PNG. Quando a animação está ativa e tem intervalo válido, **Inserir animação** exporta uma tira com selo de reprodução.
- Em curvas polares/implícitas, o domínio restringe a amostragem em θ ou x/y. Em paramétricas, o domínio controla o intervalo de `t`.
- Gráficos complexos usam coloração por domínio: matiz = argumento `arg f(z)`, brilho = módulo `|f(z)|`; a legenda mostra a chave de fase.
- **Animação** adiciona um parâmetro compartilhado `t` com intervalo mín/máx, número de passos, reproduzir/pausar e **Compartilhar t** opcional (em curvas paramétricas, onde a curva cresce com t).

## Aba Gráfico 3D

| Modo | Digite | Variáveis | Exemplo |
| --- | --- | --- | --- |
| Cartesiano | `f(x, y)` (desenhado como `z = f(x,y)`) | `x`, `y` | `sin(x)*cos(y)`, `x^2 - y^2` |
| Cilíndrico | Expressão do raio `r(θ, z)` | `theta`, `z` (e `th`) | `1 + 0.2*sin(4*theta)` |
| Esférico | Expressão do raio `r(θ, φ)` | `theta`, `phi` (e `th`, `ph`) | `1 + 0.3*sin(3*theta)*cos(2*phi)` |
| Paramétrico | Campos separados `x(u,v)`, `y(u,v)`, `z(u,v)` | `u`, `v` (e `t` com animação) | Toro: `(2+cos(v))*cos(u)`, `(2+cos(v))*sin(u)`, `sin(v)` |
| Implícito | Apenas a expressão `f(x, y, z)`; desenhado como `= 0` | `x`, `y`, `z` | `x^2 + y^2 + z^2 - 1` |
| Superfície complexa | `f(z)`, `z = x + iy` | `z` | `z^2`; escolha Real, Imaginário, Módulo ou Argumento |

Controles:

- Orbitar com arraste de um dedo; pinça aproxima a câmera quando **Bloquear domínio** está ligado. Desligue para que o zoom altere a caixa amostrada.
- **Domínio** define mín/máx explícitos de x/y/z e centro (`cx`, `cy`, `cz`) para todos os modos. **Resolução** (14–72) controla densidade da malha e custo de renderização.
- Cada superfície/entrada tem visibilidade, cor, remover/adicionar e domínios `u`/`v` ou de parâmetro por superfície quando disponíveis.
- **Grade** alterna a grade de referência. Rampas de cor de altura/valor ajudam a distinguir picos e vales; a legenda as identifica.
- **Animação** adiciona tempo `t` e oferece **Inserir quadro atual** ou **Inserir animação**. No modo paramétrico, **Compartilhar t** faz a superfície varrer com `t`.
- **Inserir gráfico** salva PNG; **Inserir animação** cria uma tira animada cujo selo restaura a configuração.

## Aba Campos

Campos desenham uma grade inteira de valores ou setas, não uma única curva.

| Modo | Campos a digitar | Variáveis | Exemplo |
| --- | --- | --- | --- |
| Escalar 2D | Uma expressão `f(x, y)` | `x`, `y` | `sin(x)*cos(y)` |
| Vetorial 2D | Duas expressões `P(x,y)`, `Q(x,y)` | `x`, `y` | `-y`, `x` para rotação |
| Escalar 3D | Uma expressão `f(x, y, z)` | `x`, `y`, `z` | `x^2 + y^2 - z^2` |
| Vetorial 3D | Três expressões `P`, `Q`, `R` | `x`, `y`, `z` | `-y`, `x`, `0` |

- **Região:** `x ±`, `y ±`, `z ±` definem a meia-largura em torno do centro (`cx`, `cy`, `cz`). **Densidade** controla espaçamento de setas/grade. Em escalar 3D, **Nível** seleciona a fatia de isosuperfície; **Mapa de cores** escolhe Jet ou outra paleta; **Colorir por valor** faz setas vetoriais usarem módulos em vez de cores por campo.
- **No caminho:** troca a exibição de grade completa para amostragem apenas ao longo de uma curva ou superfície. Em 2D informe `x(s)`, `y(s)` e intervalo `s`; em 3D informe `x(u,v)`, `y(u,v)`, `z(u,v)` e intervalo `u,v`. O campo é desenhado como polilinha/caminho colorido ou faixa de setas nesse caminho.
- **Sonda:** informe `x₀`, `y₀`, `z₀`; a leitura mostra o valor ou vetor do campo nesse ponto. Também aparece nas imagens exportadas.
- **Inserir gráfico** / **Inserir animação** exportam a vista ou animação temporal como dados PNG para a nota/tela.

## Aba Cálculo

Esta aba reúne seis ferramentas numéricas (resultados numéricos, valores, detalhes de erro/iterações e gráfico quando há pontos):

- **Derivada:** diferença central de alta ordem 0–12 num ponto; ordem 0 amostra `f`.
- **Integral:** integral definida com **Simpson adaptativo**, **Gauss–Legendre** ou **Romberg**; mostra valor, erro estimado e contagem de avaliações.
- **EDO:** resolve `dy/dx = f(x, y)` em `[x₀, x₁]` com número de passos e **Euler**, **Ponto médio**, **Heun**, **RK4** ou **Dormand–Prince 45**; plota a trajetória.
- **Raiz:** encontra raiz com **Bisseção** em `[esquerda, direita]`, **Newton** a partir de palpite ou **Secante**; mostra raiz, iterações e resíduo. Bisseção precisa de mudança de sinal.
- **Limite:** amostra os dois lados do alvo e informa um limite bilateral estável quando existe.
- **Série:** soma `a(n)` de `de` a `até` e plota somas parciais; intervalos grandes são amostrados no gráfico.

Cada ferramenta tem expressão, variável e campos numéricos próprios; troque pelo seletor no topo. Erros como falta de mudança de sinal ou resultado não finito aparecem inline.

## Aba Laboratório de dados

O Laboratório de dados transforma tabelas em gráficos e ajustes. Aceita dados numéricos colados como CSV/TSV/texto, importados de uma tabela da nota por seleção ou editados ponto a ponto.

### Formatos de importação

- **Pares de colunas:** um ponto por linha como `x y` (ou separador vírgula/ponto e vírgula/tabulação); cada duas colunas viram uma série separada.
- **`x y [erro_x] [erro_y]`:** uma série por tabela; duas colunas significam x/y, três significam x/y/erro y, quatro significam x/y/erro x/erro y.
- **Layout de tabela:** as colunas são interpretadas pela largura: 2 = x,y; 3 = x,y,erro y; 4 = x,y,erro x,erro y; caso contrário, pares consecutivos.
- Use **Substituir todas as séries** para começar do zero ou acrescente para adicionar conjuntos. Linhas em branco e células não numéricas são ignoradas.

### Gráficos, ajustes e apresentação

- Cada série tem cor, visibilidade, estilo de linha (Sólido/Tracejado/Pontilhado/Desligado), marcadores, barras de erro x/y, preenchimento opcional sob a curva, spline suave e quantidade de tangentes.
- **Ajuste:** Desligado, Linear, Polinomial (grau), Exponencial, Logarítmico, Lei de potência ou Gaussiano. Ajustes mostram equação e R² ponderado; barras de erro y funcionam como pesos quando presentes. Ajustes exponencial/potência/logarítmico ignoram pontos não positivos onde a transformação é indefinida.
- **Suavização:** Desligada, Média móvel ou Mediana com janela (janelas ímpares 3–101).
- **Títulos:** título do gráfico, rótulo x, rótulo y e paleta (Studio, Tableau, Pastel, Neon).
- **Escalas e marcações:** escala x/y Linear, Log10 ou Potência (com expoente personalizado), alvo de marcações, grade e ajuste automático do domínio. Tangentes podem ser desenhadas até uma quantidade escolhida dentro de um intervalo, ou em toda a faixa dos dados se vazio.
- **Inserir gráfico** exporta o gráfico completo como PNG; legenda, rótulos dos eixos, título, ajuste, barras de erro e tangentes usam o mesmo pipeline de renderização.

## Aba Simbólico

Informe expressão, variável (padrão `x`), ponto **Em** opcional e **ordem**, depois toque em um botão:

- **d/dx** — primeira derivada simbólica em relação à variável.
- **d²/dx²** — segunda derivada simbólica.
- **∫ dx** — integral indefinida simbólica; mostra erro se não houver forma fechada elementar.
- **Simplificar** / **Expandir** — reescrevem a expressão algebricamente.
- **Taylor** — polinômio de Taylor em torno de `Em` até ordem 1–24.
- **Resolver** — raízes de polinômio no plano complexo; exige polinômio na variável.
- **Limite** — limite simbólico quando a variável tende a `Em`, com reserva numérica.

Resultados incluem texto exato/fração, linha de detalhe e LaTeX quando disponível. A região **LaTeX** é texto selecionável para colar; as ações de inserir de gráficos/Solver/Simbólico colocam objetos editáveis na nota.

## Aba Unidades

- **Categorias:** Comprimento, Massa, Tempo, Temperatura, Corrente elétrica, Quantidade de substância, Intensidade luminosa, Ângulo, Área, Volume, Velocidade, Aceleração, Força, Energia, Potência, Pressão, Frequência, Carga, Tensão, Capacitância, Resistência, Condutância, Fluxo magnético, Densidade de fluxo magnético, Indutância, Radioatividade, Dose absorvida, Dose equivalente, Atividade catalítica, Dados, Densidade, Viscosidade dinâmica, Viscosidade cinemática, Número de onda.
- **Conversor:** informe valor ou expressão, escolha categoria e unidades De/Para, opcionalmente toque em **Inverter**, e leia **Convertido**. Conversões de temperatura incluem deslocamentos afins (°C/°F/K).
- **Equivalentes:** tabela do mesmo valor em todas as unidades da categoria.
- **Usar na Calculadora:** devolve um valor real convertido à Calculadora e avalia, trocando para a aba Calculadora.
- Entrada inválida/não numérica mostra um aviso em vez de resultado.

## Aba Referência

Pesquise o catálogo integrado de funções e constantes. Os resultados mudam ao digitar e combinam nomes, aliases, sintaxe e descrições; chips de categoria filtram a lista. Toque em uma função/constante para colocá-la na Calculadora (no cursor quando aberta pelo botão **Referência** da Calculadora; caso contrário, substituindo a expressão ativa).

- **Categorias de funções:** Elementares, Aleatórias, Números complexos, Trigonometria, Funções especiais, Bessel e Airy, Elípticas e ortogonais, Harmônicos esféricos, Teoria dos números, Ondas e formas.
- **Constantes:** `pi`, `tau`, `e`, `i`, `phi`, `gamma_e`, `inf`, `nan`, além de constantes físicas `c`, `h`, `hbar`, `G`, `kB`, `Na`, `R`, `qe`, `me`, `mp`, `mn`, `mu0`, `eps0`, `alpha_fs`, `bohr`, `Ry`, `eV`, `sigma_sb` e aliases comuns.
- **Destaques:** `abs`, `sign`, `floor`, `ceil`, `round`, `trunc`, `frac`, `min`, `max`, `mod`, `hypot`, `clamp`, `rand`, `randint`, `randn`, `randseed`, `sqrt`, `cbrt`, `root`, `exp`, `ln`, `log`, `log2`, `logn`, `sinc`, `re`, `im`, `arg`, `conj`, trig/hiperbólicas completas e inversas, `gamma`, `beta`, `factorial`, `binomial`, `erf`/`erfc`/`erfi`, Fresnel, zeta, polilog, Lambert W, AGM, Bernoulli, gama/beta incompletas, hipergeométrica, Bessel J/Y/I/K, Airy Ai/Bi, elípticas K/E/Pi, Legendre/Legendre associado/Hermite/Laguerre/Chebyshev, harmônicos esféricos, `gcd`, `lcm`, `isprime`, `prime`, `totient`, `mobius`, `sigma`, `fib`, `partitions` e ondas/formas.

## Teclado matemático

O **teclado matemático** na tela aparece ao editar fórmulas inline em texto contínuo e na entrada do Solver/Simbólico. Ele tem:

- Bloco fixo de números/operadores com dígitos, operadores, `x`, `y` e parênteses.
- Páginas de funções com frações, potências, índices, raízes quadrada/cúbica/enésima, valor absoluto, modelos de derivada/integral, somatórios/produtos, limites, infinito, setas, trig/log/exp, `π`, `e`, símbolos de comparação, letras gregas e `Δ`.
- Página **ABC** com A–Z, a–z, gregas maiúsculas/minúsculas, `∂` e `∇`.
- Pontos de página deslizáveis e controles de limpar/fechar, apagar, mover cursor esquerda/direita, **espaço** e **Enter**. `#` marca onde o cursor fica dentro de um modelo, e o texto selecionado é envolvido/substituído ao inserir um modelo.
- **Enter** executa a operação atual do Solver/Simbólico ou finaliza a fórmula; **C** limpa a entrada em foco ou fecha o teclado inline no texto.

## Animações e instâncias do Math Studio

- **Animação:** Gráfico 2D, Gráfico 3D e Campos compartilham um parâmetro de tempo `t` com intervalo mín/máx, número de passos, reproduzir/pausar e **Compartilhar t** opcional. Em modos paramétricos, Compartilhar t varre a curva/superfície com `t`; caso contrário, `t` fica disponível como variável na expressão. Inserir animação cria uma tira de imagens com selo de reprodução; tocar no selo reabre o estúdio com a configuração restaurada e reproduz.
- **Inserções estáticas** criam imagens PNG na nota/tela. A vista atual (incluindo legenda, eixos, ajuste e leitura da sonda quando aplicável) determina a imagem exportada.
- **Instância do Math Studio** é um ícone móvel separado criado em **Inserir → Instância do Math Studio**. Cada instância tem seu próprio snapshot privado do espaço de trabalho (`studioJson`) dentro da página/tela; não compartilha o espaço principal da nota e não é redimensionada pelas alças de objeto. Excluir ou substituir o documento remove os dados da instância.

## Exemplos resolvidos

| Objetivo | Passos |
| --- | --- |
| Resolver `x² − 3x + 2 = 0` exatamente | **Solver** → operação `Resolver` → expressão `x^2 - 3x + 2` → variável `x` → **Calcular**. As raízes aparecem como `1` e `2`. |
| Achar a derivada de `sin(x)·e^x` em `x = 0` | **Solver** → `d/dx` ou `f′(at)`. Para derivada exata use `d/dx` com variável `x`; para valor numérico use `f′(at)`, Em `0`, ordem `1` (Auto/Numérico). |
| Avaliar uma integral exatamente | **Solver** → `∫ₐᵇ` → expressão `x^2`, De `0`, Até `1`, Método **Simbólico** → resultado `1/3` (ou `0.333333…` em Numérico). |
| Aproximar uma integral imprópria | **Solver** → `∫ₐᵇ` → expressão `e^(-x^2)`, De `-inf`, Até `inf`, Método **Numérico** → aproximadamente `1.7724538509` (`√π`). |
| Desenhar um círculo implícito | **Gráfico 2D** → modo **Implícito** → digite `x^2 + y^2 - 9` → ajuste o domínio x/y para `-4..4` → **Inserir gráfico**. |
| Desenhar uma rosa polar | **Gráfico 2D** → modo **Polar** → expressão `2*cos(3*theta)` → **Voltas** `2` ou mais → **Inserir gráfico**. |
| Desenhar uma superfície | **Gráfico 3D** → **Cartesiano** → digite `sin(x)*cos(y)` → domínio `x,y` em `-5..5` → gire/dê zoom → **Inserir gráfico**. |
| Integrar `y' = y`, `y(0)=1` até `x=1` | **Solver** → operação **EDO** → expressão `y` (só o lado direito) → `x₀=0`, `y₀=1`, `x₁=1`, método `RK45` → **Calcular**. O resultado é aproximadamente `e`; o gráfico mostra a curva. |
| Converter `100 km/h` em `m/s` | **Unidades** → escolha **Velocidade** → De `km/h`, Para `m/s`, Valor `100` → **Convertido**; toque em **Usar na Calculadora** para voltar com `27.777…`. |
| Ajustar uma reta aos dados | **Laboratório de dados** → **Colar** linhas `x,y` ou selecione uma tabela e envie para Dados → escolha ajuste **Linear**, ajuste rótulos/escala → **Inserir gráfico**. |
| Explorar uma função complexa | **Gráfico 2D** → **Complexo** → `exp(z)` ou `z^2`; matiz é fase, brilho é módulo. |
| Inserir uma nota-calculadora reutilizável | **Inserir → Instância do Math Studio**, toque no ícone e monte o espaço de trabalho; copie o arquivo da nota/tela e ambos carregam seus próprios dados de instância. |

## Erros comuns e correções

- **“Unknown symbol x”** — na Calculadora, variáveis precisam ser atribuídas antes (`x = 3`); no Solver/gráficos o nome deve coincidir com o campo (padrão `x`). Verifique se o modo usa `theta`, `t`, `u`, `v` ou `z`.
- **Resultado trigonométrico errado** — confira o botão RAD/DEG da Calculadora. Gráficos e Solver esperam radianos; converta graus com `x*pi/180`.
- **`%` devolve um número inteiro pequeno** — `%` é módulo/resto. Para porcentagem, divida por 100.
- **“No elementary antiderivative”** — use `∫ₐᵇ` com Numérico ou Auto em vez de `∫ dx` indefinida.
- **“Not a polynomial” em Resolver** — equações transcendentes precisam do modo Numérico, de um bom Palpite ou de um colchete com mudança de sinal para bisseção.
- **Gráficos em branco** — verifique se as expressões não estão vazias, se as variáveis têm os nomes certos, se o domínio visível cobre a região interessante e se log/raiz são reais nesse intervalo.
- **Lacunas complexas em gráficos reais** — isso é intencional; `sqrt(x)` e `ln(x)` não têm valores reais no lado negativo. Use o modo Complexo para inspecionar valores complexos.
- **LaTeX não reconhecido** — cole comandos LaTeX simples como `\frac{a}{b}`, `\sqrt{x}`, `\int_{0}^{1} x^2 dx`, ou use o teclado matemático; remova Markdown/crases invertidas ao redor se estiver mal interpretado.
- **Inserir resultado desativado** — execute a operação com sucesso primeiro; a Calculadora em si não tem ação de inserir, e resultados vazios/com erro não podem ser inseridos.

## Páginas relacionadas

- [Estudo, OCR, manuscrito e IA](study-ai.md) — reconhecimento de manuscrito e recursos de IA que podem enviar fórmulas para cá.
- [Notas, desenho e páginas](notes-and-drawing.md) — como matemática editável e imagens de gráfico se comportam em páginas e telas.
- [Referência de Configurações](preferences.md) — aparência, toque e padrões que afetam notas e telas.
