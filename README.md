# Portaria

Gerenciador de eventos com inscrições e check-in presencial.

Projeto Integrador I, IFSC Câmpus Gaspar. Em preparação para o Projeto
Integrador II, em 2027.1.

**Documentação**

- [Manual do Usuário](docs/manual-do-usuario.md) · [versão em PDF](docs/manual-do-usuario.pdf):
  como usar o sistema, tela a tela, para organizador, colaborador e participante.
- [Arquitetura](docs/arquitetura.md): diagramas do fluxo de check-in, do modelo de
  dados, das dependências entre pacotes e dos perfis de execução.
- [Plano do PI-II](docs/plano-pi-ii.md): a direção de 2027.1 (um servidor, dois
  clientes), o roteiro das sprints e a proposta da Sprint 1.
- Este README: instalação, decisões técnicas e o que ficou para o PI-II.

---

## O que o sistema faz

O núcleo é uma afirmação verificável: **esta pessoa esteve fisicamente aqui**.

1. O organizador cria a própria conta, cria um evento e recebe um **link
   público de inscrição**.
2. O participante se inscreve sem login e recebe um **código de 6 caracteres**.
3. Na entrada, o operador digita o código no **painel de portaria**.
4. O sistema responde de uma entre três formas, liberado, já registrado ou não
   encontrado, e o contador de presentes atualiza na hora.

Cada evento tem a sua **equipe de organização**: quem o organiza e quem trabalha
na portaria. O papel é do vínculo com o evento, e não da conta, então a mesma
pessoa pode organizar o encontro do seu motoclube e trabalhar no de outro, e
cada conta só enxerga os eventos em que está na equipe.

Tudo o que vem depois (certificado com carga horária, retirada de kit, sorteio,
prestação de contas) é consequência dessa presença confirmada, e não altera
este núcleo.

---

## Stacks Utilizadas

| Camada | Tecnologia | Versão |
|---|---|---|
| Linguagem | Java (Temurin) | **25** |
| Framework | Spring Boot | **4.2.1** |
| Telas | Spring MVC + Thymeleaf (gera HTML5) | BOM |
| Estilo | CSS próprio, sem framework | — |
| Scripts | JavaScript padrão, sem framework nem build | — |
| Interatividade | htmx (WebJar servido pela aplicação) | **1.9.12** |
| Segurança | Spring Security | BOM |
| Persistência | Spring Data JPA + Hibernate | BOM |
| Migrações | Flyway + `flyway-database-postgresql` | BOM |
| Banco (dev) | H2 em arquivo | **2.3.232** |
| Banco (teste) | H2 em memória | **2.3.232** |
| Banco (demonstração e produção) | PostgreSQL | **19** *(driver pela BOM)* |
| Build | Maven, via wrapper (`mvnw`) | **3.9.9** |
| Banco em contêiner *(alternativa ao cluster)* | Docker, imagem `postgres` | **19** |

O Docker é a única linha que não é dependência da aplicação: ele aparece como
forma alternativa de prover o PostgreSQL durante o desenvolvimento, no lugar de
instalar o banco na máquina. **A aplicação não é distribuída como contêiner**:
não há `Dockerfile` no projeto e o artefato continua sendo o jar do Spring Boot.
Containerizar a própria aplicação é assunto de PI-II.

Os números em negrito são os que o `pom.xml` fixa. **BOM** quer dizer que a
versão vem do `spring-boot-starter-parent` 4.2.1, que a resolve e a mantém
coerente com todo o resto; `mvn dependency:tree` mostra as resolvidas.

Elas não estão escritas aqui de propósito. Número copiado à mão para dentro de
um texto envelhece em silêncio: a dependência sobe, o README continua afirmando
a versão antiga, e ninguém percebe porque nada quebra. Onde existe uma fonte
única da verdade, o lugar do número é lá.

Não há framework de CSS nem de JavaScript, e não há etapa de build de
*frontend*: são 14 templates Thymeleaf, uma folha de estilo e três scripts,
escritos à mão. A identidade visual descrita adiante depende disso, porque ela não
sobreviveria por cima de um tema pronto.

Nenhum recurso é buscado da internet em tempo de execução: as fontes (com as
licenças no repositório), o htmx e o CSS são servidos pela própria aplicação,
porque o sistema precisa funcionar sem rede no dia do evento.

---

## Convenção de idioma

O código é escrito em **português brasileiro**. O inglês aparece apenas onde é
vocabulário reservado de alguma tecnologia, e nesses casos traduzir quebraria o
funcionamento:

| Onde | Exemplo | Por quê |
|---|---|---|
| Anotações e tipos do Spring / JPA | `@Entity`, `SecurityFilterChain` | Nomes definidos pelo framework |
| Prefixos de consulta derivada | `findByCodigo`, `countByEventoId` | O Spring Data monta o SQL a partir do prefixo |
| Convenção JavaBean | `getNome()`, `setNome()` | JPA e Thymeleaf leem propriedades por ela |
| Sufixo de teste | `ServicoDeCheckInTest` | O Surefire só encontra classes terminadas em `Test` |
| Chaves de configuração | `spring.datasource.url` | Definidas pelo Spring Boot |
| Palavras da linguagem | `class`, `public`, `SELECT` | Java e SQL |

Onde a consulta é escrita à mão com `@Query`, o nome do método é livre e está em
português, por exemplo `buscarPorCodigoComEvento`. Já as propriedades próprias
da aplicação (`portaria.email.modo` e `portaria.email.remetente`) também ficam
em português e são lidas pelo record `PropriedadesDeEmail`, anotado com
`@ConfigurationProperties`. Na compilação, o `spring-boot-configuration-processor`
gera a partir dele a descrição e o autocompletar dos arquivos `.properties`, e a
IDE deixa de acusar propriedade desconhecida.

**check-in** foi mantido por ser o termo que o cliente real usa: organizador de
evento fala "fazer o check-in", não "registrar a presença".

---

## Como rodar

Para compilar e rodar os testes, requisito único: **JDK 25**. Não precisa
instalar Maven. O perfil `postgres`, que é o padrão, pede também um PostgreSQL
em `localhost:5432`, fornecido pelo cluster da máquina ou por um contêiner, como
os passos adiante mostram. Com o JDK sozinho, o caminho que roda de ponta a
ponta é o perfil `dev`. Quem acabou de clonar o repositório pode ir direto a
"Para quem acabou de clonar", logo abaixo.

O `mvnw` é o *Maven Wrapper*. Na primeira execução ele baixa o Maven 3.9.9 (uma
vez, para fora do projeto) e passa a usá-lo sempre. A versão do Maven fica assim
registrada no repositório, em `.mvn/wrapper/maven-wrapper.properties`, em vez de
depender do que cada máquina tem instalado. Quem já tem Maven pode chamar `mvn`
direto, e funciona igual, só sem essa garantia. Nos exemplos abaixo, `mvnw.cmd` é
a forma do Windows; em Linux e macOS, `./mvnw`.

São três perfis, e cada um tem o seu modo de execução. Antes dos passos, vale
separar dois eixos que é fácil embaralhar: **o perfil diz o que a aplicação
procura; quem fornece aquilo é outra coisa.**

| Perfil | O que a aplicação procura | Quem fornece |
|---|---|---|
| `postgres` | PostgreSQL em `localhost:5432/portaria` | o cluster próprio **ou** um contêiner Docker, à escolha |
| `dev` | H2 em arquivo `./data/portaria` | a própria aplicação; não exige nada instalado |
| `test` | H2 em memória | a própria aplicação, durante os testes |

O perfil `postgres` **não tem como saber quem atendeu**. O
`application-postgres.properties` pede um PostgreSQL naquele endereço, com banco,
usuário e senha `portaria`, e pronto. Foi exatamente isso que o teste de 29/10
mostrou: mesmo perfil, mesmo comando, mesma configuração, e do outro lado um
contêiner no lugar do cluster. A aplicação não percebeu diferença, e é esse o
ponto.

Os dois disputam a porta 5432, então vale um por vez. O critério prático é o que
acontece com os dados: o **cluster** os mantém entre sessões, e é o que você quer
quando está desenvolvendo ao longo de dias; o **contêiner** os descarta no
`docker rm -v`, e é o que você quer quando precisa de um banco limpo.

### Para quem acabou de clonar

Dois caminhos, nesta ordem.

**O mais rápido**, sem instalar banco nenhum:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Sobe em H2, num arquivo criado sozinho em `./data/portaria`, e funciona sem
rede. O perfil precisa ser pedido assim porque o padrão é `postgres`.

**O completo**, no banco de verdade, para quem tem Docker:

```powershell
docker run -d --name portaria-db -p 5432:5432 -e POSTGRES_DB=portaria -e POSTGRES_USER=portaria -e POSTGRES_PASSWORD=portaria postgres:19
```

```powershell
.\mvnw.cmd spring-boot:run
```

Dê uns segundos entre um comando e outro: o `docker run` devolve o prompt antes
de o banco aceitar conexão. O segundo comando não leva perfil porque `postgres`
já é o padrão, e o Flyway cria o esquema inteiro na primeira subida.

Em qualquer um dos dois, o sistema fica em <http://localhost:8080>. Entre com
`admin@portaria.local` e senha `portaria123`: essa conta é semeada na primeira
execução de cada banco, junto com um evento de exemplo com quatro inscritos,
para haver o que demonstrar imediatamente.

Os comandos de `pg_ctl` que aparecem logo adiante são de uma instalação local do
PostgreSQL, com caminhos da máquina de desenvolvimento. Em outra máquina, o
contêiner acima é o caminho.

**Se o build falhar** com `release version 25 not supported` ou com
`class file version 69.0`, o JDK ativo não é o 25. Confira com `.\mvnw.cmd -v`:
a linha `Java version` precisa dizer 25. O projeto compila com Java 25 e não
roda em versões anteriores, então nesse caso a saída é instalar o JDK 25 e
apontar o `JAVA_HOME` para ele.

### Perfil `postgres`: o principal

É o banco que a aplicação tem em produção, e é nele que o sistema deve ser visto
funcionando. O cluster não sobe junto com o Windows (ver "Ambiente"), então a
rotina começa iniciando o banco.

**Na primeira vez**, o cluster e o banco precisam ser criados, ver "Subir o
PostgreSQL local", adiante. Depois disso, só os passos abaixo. Pelo contêiner
não existe primeira vez: o `docker run` do passo 1 cria banco, usuário e senha
a partir das variáveis que recebe, e o cluster nem precisa estar instalado.

**1. Subir o banco**: pelo cluster próprio, numa janela dedicada que fica
segurando o servidor:

```powershell
cd "C:\Program Files\PostgreSQL\19\bin"
.\postgres.exe -D "$env:USERPROFILE\pgdata-portaria"
```

O caminho natural seria o `pg_ctl`, que sobe o servidor em segundo plano e devolve
o prompt. Ele não é usado aqui porque o `pg_ctl` da build 19.0 para Windows não
aceita argumento nenhum, nem `--version`: responde `modo de operação ... é
desconhecido` e sai. O `pg_ctl` do 18.7 responde normalmente na mesma máquina e no
mesmo terminal, então é regressão da versão, não configuração da máquina. O
`postgres.exe` faz o mesmo trabalho em primeiro plano, e de quebra deixa o log à
vista.

Ou, se preferir o contêiner (mesma porta, mesmas credenciais, banco limpo):

```powershell
docker run -d --name portaria-db -p 5432:5432 -e POSTGRES_DB=portaria -e POSTGRES_USER=portaria -e POSTGRES_PASSWORD=portaria postgres:19
```

Um ou outro, nunca os dois: com o cluster no ar, o `docker run` falha com
`port is already allocated`. Detalhes em "Caminhos alternativos", adiante.

**2. Conferir que ele aceita conexão**

```powershell
& "C:\Program Files\PostgreSQL\19\bin\pg_isready.exe" -h localhost -p 5432
```

Esperado: `localhost:5432 - aceitando conexões`. O passo parece dispensável e não
é: pelo contêiner, o `docker run` devolve o prompt antes de o servidor estar
pronto, e subir a aplicação nesse intervalo dá um erro de conexão que parece
problema de configuração sem ser. Pelo cluster próprio, a linha `sistema de banco
de dados está pronto para aceitar conexões`, na janela do servidor, diz o mesmo.

Se vier `nenhuma resposta`, o passo 1 não funcionou, e não adianta seguir.

**3. Rodar os testes**

```powershell
.\mvnw.cmd clean test
```

Esperado: `Tests run: 79, Failures: 0, Errors: 0`.

**4. Subir a aplicação**

```powershell
.\mvnw.cmd spring-boot:run
```

Sem parâmetro: `postgres` é o perfil padrão desde a Sprint 5, declarado em
`application.properties`. Assim não há como demonstrar o sistema em H2 por
engano: para isso seria preciso pedir o perfil `dev` explicitamente.

Se precisar informar o perfil mesmo assim, as aspas em volta do `-D...` são
obrigatórias no PowerShell:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

Sem elas o PowerShell parte o argumento no ponto, e o Maven recebe
`.run.profiles=postgres` como se fosse uma fase do ciclo de vida, e o erro é
`Unknown lifecycle phase`, que não diz nada sobre aspas.

**5. Usar**: <http://localhost:8080>. No log, a linha
`The following 1 profile is active: "postgres"` confirma que você está no banco
certo, e não no H2.

**6. Encerrar a aplicação**: `Ctrl+C` no terminal onde ela está rodando.

**7. Parar o cluster**: `Ctrl+C` na janela onde o `postgres.exe` está rodando.

Com o contêiner, o equivalente é `docker stop portaria-db`, e `docker rm -v
portaria-db` se quiser descartar os dados junto.

Não é obrigatório, mas banco no ar à toa ocupa memória e segura a porta 5432,
e esquecer disso é o que faz a próxima tentativa de usar outra instalação de
PostgreSQL falhar sem explicação.

### Perfil `dev`: clone e rode

Não exige nada instalado além do JDK, e funciona sem rede. É o caminho de quem
abre o projeto pela primeira vez, e a alternativa confiável quando o cluster não
sobe.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Precisa ser pedido explicitamente: o padrão é `postgres`. O banco é um arquivo H2 em
`./data/portaria`, criado sozinho, e pode ser inspecionado ao vivo em
`/h2-console` (URL JDBC `jdbc:h2:file:./data/portaria`, usuário `sa`, senha em
branco). Esse console **só existe neste perfil**.

### Perfil `test`: só durante os testes

```powershell
.\mvnw.cmd clean test
```

Roda contra um H2 **em memória**, que nasce e morre com o processo. Não tem
endereço e não toca em nenhum dos outros bancos. Prova que o código está íntegro,
mas quem prova que o esquema do PostgreSQL está correto é a subida no perfil
`postgres`, onde o `ddl-auto=validate` derruba a aplicação se as entidades não
baterem com as migrações.

O `clean` está aí de propósito: sem ele, o Maven reaproveita o que está em
`target/` e pula a compilação, o que esconde erro de versão de JDK até o momento
mais inconveniente.

### Entrar no sistema

| | |
|---|---|
| E-mail | `admin@portaria.local` |
| Senha | `portaria123` |

O login é pelo **e-mail**, não por um apelido: para o Spring Security, o
identificador da conta é o endereço, o mesmo que a recuperação de senha usa
para achar a pessoa. Errar o identificador devolve a mesma mensagem que errar
a senha ("credenciais inválidas"), de propósito, para não revelar quais
e-mails têm conta.

Essa conta é semeada na primeira execução de cada banco, junto com um evento de
exemplo com quatro inscritos, e é a organizadora dele, para haver o que
demonstrar imediatamente. Como o sistema permite alterar e-mail e senha pelas
próprias telas, **estes valores valem enquanto ninguém os tiver trocado**. Vale
conferir antes de apresentar.

Qualquer outra conta nasce pelo **Criar conta**, na tela de entrada. A senha é
definida pelo link que vai por e-mail; no modo `log`, que é o padrão, esse
e-mail sai impresso no console da aplicação, com o link dentro.

### Roteiro de demonstração (3 minutos)

1. Entrar em `/login`.
2. Abrir o evento de exemplo e **copiar o link público**.
3. Abrir o link em uma aba anônima e fazer uma inscrição, anotando o código.
4. Voltar ao painel e clicar em **Abrir painel de portaria**.
5. Digitar o código e confirmar (botão **Confirmar entrada** ou Enter) → entrada
   liberada, contador sobe.
6. **Digitar o mesmo código de novo** → "já registrado", e o contador *não* sobe.
   Este é o ponto técnico central da entrega.
7. Digitar um código inventado → não encontrado.

### Roteiro de demonstração: equipe e acesso (2 minutos)

1. Na tela de entrada, **Criar conta** com um e-mail novo. Copiar o link do
   console, definir a senha e entrar: a lista de eventos vem vazia.
2. Cadastrar um evento: a conta vira organizadora dele.
3. Trocar na URL o número do evento pelo do evento de exemplo → **Acesso
   negado**. Esta é a outra metade do ponto técnico: cada equipe só enxerga os
   próprios eventos, e quem decide é a cadeia de filtros, antes do controlador.
4. Na **Equipe**, incluir um colaborador e mostrar o convite no console.

No perfil `postgres`, o banco é inspecionado com qualquer cliente (a extensão de
PostgreSQL do VS Code, o DBeaver ou o `psql`) em `localhost:5432`, banco
`portaria`, usuário `portaria`. No perfil `dev`, pelo `/h2-console` embutido.

---

## Decisões de arquitetura

> Os diagramas estão em **[docs/arquitetura.md](docs/arquitetura.md)**: fluxo do
> check-in ponta a ponta, modelo de dados, dependências entre pacotes, perfis e
> fornecedores de banco, e o fluxo da inscrição pública. Esta seção explica as
> decisões; lá elas estão desenhadas.

**Monolito modular, um pacote por domínio.** `evento`, `inscricao`, `checkin`,
`usuario`, e `email` como folha que todos usam. As telas do organizador ficam em
`organizacao`, porque juntam evento, inscritos e entradas; dentro de `evento`,
fechariam um ciclo entre os pacotes.
Microsserviços foram descartados: não há problema de escala nem de times
independentes que os justifique, e o custo operacional destruiria o prazo.

**Renderização no servidor (Thymeleaf) com htmx, sem SPA.** Uma SPA exigiria
projeto separado, CORS, autenticação por token, build próprio e estado
duplicado: cada tela viraria duas tarefas. O htmx entrega a interatividade
necessária (o painel de portaria se atualiza sem recarregar) mantendo um único
artefato de implantação.

**Um servidor, dois clientes** *(decidido para o PI-II)*. O sistema continua na
web e ganha um app instalável, para quem prefere ter o aplicativo no celular.
Os dois falam com o mesmo servidor, as mesmas regras e o mesmo banco; não são
dois sistemas. A decisão anterior continua valendo para quase tudo: só a tela
do portão vira um cliente local, porque é a única que precisa funcionar sem
rede, e só ela paga o custo listado acima (API com token, build próprio). O
detalhamento, com o que esse modelo exige e a ordem das sprints, está no
[Plano do PI-II](docs/plano-pi-ii.md).

**Idempotência garantida no banco, não só no código.** A tabela `check_in` tem
`UNIQUE (inscricao_id)`. Uma consulta prévia cobre o caso comum; a restrição
cobre a corrida entre dois operadores escaneando em portões diferentes. Só a
consulta prévia seria um *check-then-act*.

**A gravação vive em transação própria** (`RegistroDePresenca`). Quando a
restrição dispara, a transação corrente fica marcada como *rollback-only*;
isolando a gravação, o serviço captura a violação já fora da transação morta e
continua atendendo a fila.

**Alfabeto do código sem caracteres ambíguos** (sem `0`/`O`, sem `1`/`I`/`L`).
Sob chuva, no escuro e com fila andando, um caractere ambíguo custa mais tempo
que um código um pouco maior.

**Leitor USB sai de graça.** Leitores de código de barras se comportam como
teclado (HID): digitam o código e pressionam Enter. O campo de digitação manual
*é* a integração com o hardware, sem driver, sem SDK, sem dependência. O botão
"Confirmar entrada" existe ao lado dele para o celular, onde não há tecla Enter
evidente; os dois caminhos levam à mesma submissão.

**O papel é do evento, e não da conta.** Uma conta, sozinha, não dá acesso a
evento nenhum. A tabela `membro_equipe` liga pessoa e evento com o papel dela
ali, organizador ou colaborador, e `UNIQUE (evento_id, usuario_id)` garante um
papel por pessoa em cada evento. Até o PI-I o papel ficava na conta, e todo
organizador administrava todos os eventos. Bastava enquanto havia um
organizador só; com cada motoclube criando a própria conta, um organizador
editaria, encerraria e exportaria os inscritos do evento de outro.

**O acesso a cada evento é decidido na cadeia de filtros, num lugar só.** A
regra lê o id da URL e pergunta à equipe daquele evento: a portaria aceita
qualquer membro, o resto de `/eventos/{id}` só organizador. Nenhum controlador
confere acesso, então uma rota nova debaixo de `/eventos/{id}` já nasce
protegida. Evento de outra equipe, evento inexistente e id que não é número
recebem o mesmo 403, para o sistema não confirmar que um evento existe. O
`AcessoAosEventosTest` bate em todas as rotas do evento com três contas, de duas
equipes, passando pela cadeia de filtros inteira.

**Nenhuma resposta revela quem tem conta.** O login, a recuperação de senha e o
cadastro respondem igual, exista ou não a conta, e nenhum dos três faz dentro
da requisição um trabalho demorado que só aconteça quando a conta existe. Por
isso todo e-mail sai pela `CaixaDeSaida`, depois do commit e numa
linha de execução própria: com o SMTP dentro da requisição, pedir a recuperação
para um e-mail com conta demorava mais, e dava erro 500 quando o servidor de
e-mail caía. O cadastro inteiro também roda em segundo plano, porque só o
caminho da conta nova passa pelo BCrypt.

**Migrações com Flyway, em SQL padrão.** O esquema é criado exclusivamente pelas
migrações e o Hibernate roda em `validate`. O SQL evita tipos proprietários, de
modo que a mesma migração roda nos dois, o que deixou de ser promessa em
29/10/2026, quando o esquema foi construído do zero num PostgreSQL em contêiner
sem uma linha de SQL ter sido reescrita.

---

## Identidade visual

O sistema tinha um tema escuro competente e genérico: cartões de canto
arredondado, cinza neutro, um âmbar qualquer. Funcionava e não dizia nada. A
identidade **"Cancela · noite fria"** existe para que cada decisão visual tenha
um motivo de domínio, e não de gosto.

**A marca é uma cancela erguida**: poste, braço inclinado, luz na ponta. Três
formas, que é o que sobrevive a 20 px na aba do navegador. A escolha foge de
caveira, guidão e chama: marcas assim prendem o sistema a um único tipo de
evento, e ele também atende encontro cultural, feira e festa de clube. É
desenhada em SVG dentro do HTML, sem biblioteca de ícones e sem requisição
extra, e puxa as cores da folha de estilo, então acompanha o tema sozinha.

**Três decisões se repetem em toda tela**, e é a repetição que separa um
projeto de um tema pronto:

1. **Faixa de risco.** A diagonal âmbar e preta é barreira: cancela, fita de
   isolamento, portão. Aparece no topo da barra superior, no cartão de login e
   no indicador que importa. Em nenhum outro lugar: motivo que aparece em tudo
   deixa de ser motivo e vira papel de parede.
2. **Cantos retos de 4 px.** Placa metálica, não cápsula. A única exceção são
   os itens da barra superior, redondos de propósito, porque cápsula lê como
   "estado/sessão", e nada mais na interface é estado.
3. **Tipografia de sinalização.** Oswald em caixa alta com entreletra aberta em
   títulos, rótulos de campo, cabeçalhos de tabela e botões. Inter só no texto
   corrido, onde ler importa mais que anunciar.

**Cada cor tem uma função só**, e é por isso que são quatro e não uma paleta:

| Cor | Papel |
|---|---|
| Âmbar `#FFB224` | A marca e a ação principal |
| Lima `#C9F23F` | **Só** liberação de entrada na portaria |
| Verde `#4FB477` | Confirmações comuns ("senha alterada"), discreto para não roubar o significado do lima |
| Vermelho `#F2564B` | Recusa e perigo |

**Três fontes embarcadas, 116 KB, nenhum CDN.** A portaria de um evento ao ar
livre é justamente onde falta sinal, e a apresentação também precisa rodar sem
internet. São arquivos variáveis com o subconjunto latino, que já cobre todos os
acentos do português. A escolha da monoespaçada é funcional, não estética: na
JetBrains Mono o zero é cortado, o `1` tem base e o `I` tem serifa, então `0/O` e
`1/l/I` não se confundem quando o operador digita o código lido do celular do
participante.

**Nenhum `style=` nos templates.** Havia 17 espalhados, incluindo a mesma caixa
verde de sucesso escrita à mão em sete arquivos. Estilo embutido no HTML não
aparece na folha, não pode ser reaproveitado e precisa ser corrigido arquivo por
arquivo quando o tema muda. O Thymeleaf monta o HTML; o visual está todo no CSS.

### Acessibilidade

Não é item de conformidade: é o que faz a tela funcionar no escuro, de luva e com
fila andando.

- **Cor nunca decide sozinha.** Lima e âmbar são próximos para quem tem
  daltonismo vermelho-verde, então todo resultado leva ícone (✓, !, ✕) e rótulo
  escrito. A cor reforça, nunca informa sozinha.
- **A área de retorno tem altura mínima fixa**, para o campo não subir e descer a
  cada leitura. Elemento que se mexe é elemento que se erra.
- **`aria-live="assertive"`** no retorno do check-in: o leitor de tela anuncia o
  resultado sem o operador procurar.
- **Aviso sonoro** com três sinais distintos (um sino para liberado, dois tons
  iguais para já registrado, um grave áspero para desconhecido), gerados pelo
  próprio navegador, sem arquivo de áudio e sem internet. No portão o operador
  olha para a pessoa, não para a tela.
- **Alvos grandes no celular.** O botão de confirmação cresce em telas estreitas,
  e a altura vem de espaçamento e não de medida fixa, para acompanhar quem
  aumenta o tamanho do texto no sistema.
- **Falha de rede aparece na tela.** Antes, se a requisição não chegasse, nada
  mudava e o operador achava que tinha registrado a entrada.
- **`color-scheme: dark`**, que faz o calendário nativo dos campos de data abrir
  escuro em vez de branco sobre a página escura.
- Foco visível igual em toda a aplicação, atalho "Ir para o conteúdo" e
  `prefers-reduced-motion` respeitado.

---

## Atualização para Spring Boot 4 e Java 25

O projeto nasceu em Spring Boot 3.5 com Java 21. O suporte OSS do 3.5 encerrou em
30/06/2026, e a entrega final vai até meados de 2027, e passar um ano sem correção
de segurança não se sustentava. A migração foi feita em 12/09/2026, para **Spring
Boot 4.1.1, Spring Framework 7 e Hibernate 7**.

Em 08/12/2026 o projeto passou para o **Spring Boot 4.2.0**, com Spring Framework
7.1 e Hibernate 7.4.15. Dessa vez nada exigiu intervenção: os 34 testes passaram,
a aplicação subiu no perfil `postgres` sem uma linha de código alterada e a
subida caiu de dez para seis segundos e meio.

Em 20/12/2026 veio o **4.2.1**, correção dentro da mesma linha. O Hibernate foi
de 7.4.15 para 7.4.18, o Flyway ficou no 12.11.0 e os 34 testes passaram sem
mudança de código.

**Java 25, e não 26.** O 25 é LTS; o 26 é *feature release*, com cerca de seis
meses de vida, e seria substituído pelo 27 poucas semanas depois. O alvo foi
escolhido pelo horizonte do projeto, não pelo número maior.

Quatro mudanças exigiram intervenção, e nenhuma delas era evidente:

**A integração Thymeleaf + Spring Security deixou de ser um módulo à parte.** O
repositório `thymeleaf-extras-springsecurity` foi arquivado em abril de 2026 e o
código absorvido pelo Thymeleaf 3.2. A dependência sai do `pom.xml` e o
`${#authentication}` continua funcionando, agora vindo do
`spring-boot-starter-thymeleaf`.

**No Boot 4, o starter é o contrato.** As autoconfigurações foram retiradas do jar
monolítico `spring-boot-autoconfigure` e distribuídas em módulos por tecnologia.
Com apenas `flyway-core` no classpath, a biblioteca existe mas a ligação com o
Spring não: as migrações não rodam, sem log e sem erro, e o Hibernate falha
depois, reclamando de uma tabela ausente. A troca por `spring-boot-starter-flyway`
resolve. Módulo de autoconfiguração ausente falha igual a biblioteca ausente: em
silêncio.

**`AntPathRequestMatcher` foi removido no Spring Security 7**, substituído por
`PathPatternRequestMatcher`. O `ConfiguracaoSeguranca` já usa o novo, declarando
um `Builder` uma vez e reaproveitando nos três pontos de rota.

**O console do H2 ganhou módulo próprio (`spring-boot-h2console`).** Seguindo a
mesma modularização das autoconfigurações no Boot 4, ter apenas `com.h2database:h2`
no `pom.xml` não registra o `/h2-console` nem seus metadados: a chave
`spring.h2.console.enabled` passa a ser apontada como desconhecida pela IDE e o
console não sobe no perfil `dev`. A inclusão de
`org.springframework.boot:spring-boot-h2console` no `pom.xml` restaura a
autoconfiguração.

Esta foi descoberta tarde, em 15/12/2026, e por isso aparece depois do registro
da atualização para o 4.2.0: nada no build acusava. Os testes rodam no perfil
`test` e o perfil `postgres` não usa H2, então o console quebrado desde setembro
só apareceu quando a IDE apontou a chave como desconhecida. O efeito colateral
era pior que o console ausente: o `ConfiguracaoSeguranca` lê essa mesma chave
para liberar `/h2-console/**`, ignorar CSRF e soltar o `X-Frame-Options` naquela
rota, ou seja, a segurança ficava afrouxada para um caminho que respondia 404.

---

## Banco de dados: três perfis, dois bancos

A troca é de **configuração, não de código**. Nenhuma migração foi
reescrita: elas estão em SQL padrão desde a primeira sprint, e esta seção é a
cobrança dessa aposta.

O projeto tem três perfis. O banco é a diferença principal, e o perfil `dev`
liga, além disso, o console do H2:

| Perfil | Banco | Papel |
|---|---|---|
| `dev` | H2 em arquivo (`./data/portaria`) | Porta de entrada e alternativa de emergência. Não exige nada instalado e funciona sem rede. |
| `test` | H2 em memória | Só durante `./mvnw test`. Nasce e morre com o processo; não tem endereço. |
| `postgres` *(padrão)* | PostgreSQL | **Perfil de demonstração e de produção.** É nele que o sistema deve ser visto funcionando, e é o que sobe quando nenhum perfil é informado. |

**A partir da Sprint 5, `postgres` é o perfil de trabalho.** Desenvolvimento
diário e demonstrações acontecem nele, porque é o banco que a aplicação terá em
produção e porque algumas diferenças de comportamento só aparecem ali: o
PostgreSQL aborta a transação inteira quando uma restrição estoura, enquanto o
H2 é mais tolerante. É exatamente por isso que a gravação da presença vive em
transação própria (ver "Decisões de arquitetura"); rodando em PostgreSQL, uma
regressão nesse ponto aparece no mesmo dia.

O `dev` **não** foi aposentado, e isso é deliberado. Ele é o caminho de quem
clona o projeto pela primeira vez, é o que permite demonstrar a portabilidade ao
vivo (a mesma migração, o mesmo código, outro banco) e é a alternativa
confiável se o cluster local não subir na hora de apresentar.

Perfil não é ambiente. Os três são a mesma aplicação, na mesma máquina, com
configurações diferentes: `dev` e `postgres` respondem no mesmo
`http://localhost:8080` e por isso sobem um de cada vez. Um ambiente de produção
de verdade seria a aplicação instalada num servidor, com `SPRING_PROFILES_ACTIVE`
e as credenciais vindo do ambiente, assunto de PI-II.

```sh
./mvnw spring-boot:run                                 # postgres (padrão)
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev  # H2 em arquivo
```

### Subir o PostgreSQL local

Esta seção cria o cluster e o banco, operação que acontece **uma vez** na vida
da máquina. A rotina de todo dia (iniciar, rodar, parar) está em "Como rodar", no
começo deste documento.

O cluster **não sobe junto com o Windows**, por decisão, e o porquê está em
"Ambiente", adiante. E vale guardar um ponto que confunde: DBeaver, a extensão de
PostgreSQL do VS Code e o `psql` **não iniciam** o banco. Eles abrem conexão com
um servidor que já precisa estar no ar; sem ninguém rodando, o que vem é
`conexão recusada`, nas duas pilhas, IPv6 e IPv4. Quando só uma das duas falha,
aí sim o problema costuma ser de configuração de escuta.

#### Só na primeira vez

```powershell
& "C:\Program Files\PostgreSQL\19\bin\initdb.exe" -D "$env:USERPROFILE\pgdata-portaria" -U postgres -W --encoding=UTF8
```

```powershell
& "C:\Program Files\PostgreSQL\19\bin\psql.exe" -h localhost -p 5432 -U postgres -c "CREATE USER portaria WITH PASSWORD 'portaria';" -c "CREATE DATABASE portaria OWNER portaria;"
```

O `psql` acima precisa do cluster já iniciado, ou seja, subir o servidor
(passo 1 de "Como rodar") vem entre os dois comandos. O `CREATE USER` e o
`CREATE DATABASE` existem porque as credenciais do
`application-postgres.properties` são `portaria`/`portaria`, e não as do
superusuário.

O banco pode ficar vazio: o Flyway cria o esquema inteiro, da V1 à V8, na
primeira execução da aplicação.

#### Caminhos alternativos

**Docker**: um comando no lugar de toda a criação do cluster. Exige o Docker
Desktop aberto e com o motor no ar (ver "Ambiente"), e a porta 5432 livre: o
contêiner e o cluster próprio disputam a mesma, e com o cluster no ar o
`docker run` falha com `port is already allocated`.

No PowerShell, em **uma linha só**, porque a barra invertida de continuação é sintaxe
de shell Unix e não funciona lá:

```powershell
docker run -d --name portaria-db -p 5432:5432 -e POSTGRES_DB=portaria -e POSTGRES_USER=portaria -e POSTGRES_PASSWORD=portaria postgres:19
```

Em Linux ou macOS:

```sh
docker run -d --name portaria-db -p 5432:5432 \
  -e POSTGRES_DB=portaria -e POSTGRES_USER=portaria \
  -e POSTGRES_PASSWORD=portaria postgres:19
```

O `docker run` devolve o identificador do contêiner assim que ele inicia, o que
não significa que o banco já aceite conexão, porque o PostgreSQL ainda inicializa o
diretório de dados por dentro. Vale o mesmo `pg_isready` do passo 2 de "Como
rodar" antes de subir a aplicação.

Daí em diante, a rotina é a de "Como rodar" a partir do passo 3, e o contêiner
substitui apenas os passos 1 e 2. Para parar e remover:

```powershell
docker stop portaria-db
docker rm -v portaria-db
```

**O `-v` não é detalhe.** O `docker rm` sozinho descarta o contêiner, mas o banco
vive num volume anônimo que sobrevive a ele e fica órfão, ocupando disco até
alguém rodar `docker volume prune`. Foi assim que sete volumes se acumularam
nesta máquina até dezembro de 2026. Com `-v`, contêiner e volume saem juntos, que
é o que se quer de um banco descartável de desenvolvimento, e é a diferença em
relação ao cluster próprio, que sobrevive entre sessões. Para só pausar sem
perder nada, use `docker stop` e depois `docker start portaria-db`.

**PostgreSQL como serviço do Windows**: com o serviço no ar, basta criar o
usuário e o banco, no `psql`:

```sql
CREATE USER portaria WITH PASSWORD 'portaria';
CREATE DATABASE portaria OWNER portaria;
```

### Por que as migrações atravessaram sem mudança

Não foi sorte; foram decisões tomadas antes de serem necessárias:

- **`GENERATED BY DEFAULT AS IDENTITY`**, que é SQL padrão, em vez de
  `AUTO_INCREMENT` ou `IDENTITY` no dialeto do H2. As entidades usam
  `GenerationType.IDENTITY`, que casa com coluna de identidade nos dois bancos.
- **Nenhum identificador entre aspas.** Sem aspas, o PostgreSQL rebaixa para
  minúsculas e o H2 eleva para maiúsculas; qualquer nome citado literalmente
  passaria a existir só em um dos dois.
- **Nenhuma palavra reservada como nome.** `local_evento` em vez de `local`,
  `usuario` em vez de `user`.
- **Apenas tipos que os dois têm**: `BIGINT`, `INTEGER`, `VARCHAR(n)`,
  `TIMESTAMP`, `BOOLEAN`.

O `spring.jpa.hibernate.ddl-auto=validate` é o juiz disso tudo: se o esquema
criado pelo Flyway no PostgreSQL não batesse com as entidades, a aplicação não
subiria. Subir já é a prova.

### O Flyway precisa do módulo do banco

Uma pedra no caminho que não estava documentada em lugar nenhum e custou duas
tentativas: a partir do Flyway 10, **o suporte a cada banco vive num módulo
separado**. O `flyway-core` sozinho não reconhece PostgreSQL: ele conecta,
pergunta a versão, não encontra nenhum tipo de banco registrado que a atenda e
recusa com:

```
FlywayException: Unsupported Database: PostgreSQL 19.0
```

A mensagem sugere versão velha, e não é: subir o Flyway para a versão mais
recente dá exatamente o mesmo erro. O que falta é a dependência:

```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-database-postgresql</artifactId>
    <scope>runtime</scope>
</dependency>
```

O H2 nunca precisou disso porque o suporte a ele já vem embutido no núcleo,
o que torna o problema invisível até o dia em que o segundo banco entra.

### O aviso do Flyway no PostgreSQL 19

Rodando no 19 aparece uma linha que não é erro e não pede ação:

```
WARN o.f.c.internal.database.base.Database : Using PostgreSQL 19.0 which is newer
than the version Flyway has been verified with. The latest verified version of
PostgreSQL is 18.
```

O Flyway mantém uma lista das versões contra as quais foi testado, e o 19 saiu
depois da versão que a BOM do Spring Boot fixa. As migrações aplicam
normalmente, porque são SQL padrão desde a primeira sprint: em 23/12/2026, num
`postgres:19` recém-criado, o Flyway aplicou da V1 à V8 e a aplicação subiu.

A atualização para o Spring Boot 4.2.0, em 08/12/2026, trouxe o Flyway 12.11.0 e
o aviso continuou: essa versão também verifica só até o PostgreSQL 18. O 4.2.1,
em 20/12/2026, manteve o mesmo Flyway, então nada mudou. Na última conferência,
em 30/12/2026, nenhuma versão do Flyway (a mais recente era a 13.15.0) cobria
ainda o 19. O aviso some quando a BOM trouxer um Flyway que cubra o 19, ou antes,
se a versão for fixada no `pom.xml`. O acompanhamento está na issue #6: uma
conferência agendada todo mês e, a partir da Sprint 1, a CI (#16) rodando a
suíte contra um `postgres:19`, que mostra o aviso no log de cada execução.

### Credenciais

As do arquivo `application-postgres.properties` são do banco **local**, e por
isso podem ficar no repositório. Em produção nada delas se aplica: o provedor
injeta `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e
`SPRING_DATASOURCE_PASSWORD` no ambiente, e os valores do arquivo nem chegam a
ser lidos. Senha de produção em arquivo versionado é vazamento, não
configuração.

### O console do H2 não vaza para produção

O console exige duas exceções de segurança: ignorar CSRF na rota dele e
afrouxar `X-Frame-Options` para `SAMEORIGIN`, porque roda dentro de um frame.
Essas exceções estão amarradas à propriedade `spring.h2.console.enabled`, e
**não** ao nome do perfil.

A diferença importa: amarrar ao perfil deixaria as exceções valendo em qualquer
ambiente que por descuido subisse como `dev`, mesmo sem console nenhum.
Amarradas à propriedade, elas existem exatamente enquanto existe aquilo que as
justifica. No perfil `postgres` o console não sobe, e a aplicação roda com CSRF
íntegro e `X-Frame-Options` em `DENY`.

### Os testes continuam no H2

De propósito. Apontá-los ao PostgreSQL os deixaria lentos e dependentes de um
serviço rodando, e eles precisam rodar em qualquer máquina, offline, em
segundos.

O custo honesto disso é que a suíte não prova compatibilidade com o PostgreSQL;
quem prova é subir a aplicação no perfil `postgres` com `validate` ligado. Para
fechar essa lacuna de vez bastaria **um** teste de integração com Testcontainers,
ao preço de o build passar a exigir Docker. Fica anotado para o PI-II.

---

## Levantado com o domínio

Registro de uma observação feita por quem organiza e frequenta encontros de
motoclube, e que corrige uma premissa do projeto:

> Encontros de motoclube costumam flexibilizar bastante as inscrições tardias,
> para o dia do evento, ou para o segundo dia. Varia com a organização, mas é
> normal.

**Consequência 1.** O encerramento de inscrições não é um estado final. É um
interruptor de rotina: fecha-se na véspera para fechar a contagem do kit e
reabre-se no sábado quando aparece gente no portão. Por isso `encerrar` e
`reabrir` são simétricos, e o evento encerrado continua editável.

**Consequência 2.** Inscrever alguém no próprio portão deixa de ser recurso
secundário e passa a ser caminho principal. Foi promovido ao topo do backlog.

**Consequência 3.** Em evento de dois dias, uma presença por inscrição não
basta: interessa saber quem esteve no sábado e quem esteve no domingo. Isso
reabre a discussão de check-in por dia ou por atividade, e não apenas por evento.

---

## Ambiente: duas decisões

Nenhuma das duas é do projeto, ambas são da máquina de desenvolvimento. Ficam
registradas aqui porque custaram tempo e vão voltar a custar se ninguém lembrar
do contexto.

As duas seguem o mesmo princípio: **serviço de desenvolvimento sobe sob demanda,
não junto com o sistema operacional.** E as duas esbarraram no mesmo
mal-entendido: ferramenta cliente não inicia servidor, ela só conecta.

### Decidido: o PostgreSQL sobe sob demanda, não como serviço

O serviço `postgresql-x64-18` não inicia. Roda com `NT AUTHORITY\NetworkService`
e falha sem escrever nada no log do PostgreSQL nem no log de eventos do Windows,
ou seja, morre antes de o servidor chegar a subir. O diretório de dados está
íntegro (a última execução, em 10/10/2026, terminou com desligamento limpo).

**Não vamos consertar, e isso é escolha, não desistência.** Banco de
desenvolvimento não precisa subir junto com o sistema operacional: fica ocupando
memória e porta o dia inteiro para ser usado em uma fração dele. O projeto usa um
cluster próprio, iniciado à mão quando se vai trabalhar com PostgreSQL, e
encerrado depois.

Vale saber o que isso implica, porque é fácil se enganar: DBeaver, a extensão do
VS Code e o `psql` **não iniciam o banco**. Eles abrem uma conexão para um
servidor que já precisa estar no ar, e com nenhum rodando, o que se recebe é
`conexão recusada`. Subir o servidor vem antes, sempre.

### Decidido: o Docker também sobe sob demanda

O Docker Desktop funciona nesta máquina. O erro `failed to connect to the docker
API` em `npipe:////./pipe/dockerDesktopLinuxEngine`, registrado antes como
defeito, era outra coisa: o motor não estava no ar quando o comando foi dado.
Mesmo mal-entendido do PostgreSQL: `docker ps` e `psql` conectam, não iniciam.

A rotina é a mesma: abrir o Docker Desktop, esperar o indicador do canto inferior
esquerdo ficar verde em `Engine running`, usar, e fechar ao terminar. O
`wsl -l -v` confirma de fora: com o motor no ar, a distribuição `docker-desktop`
aparece como `Running`.

O WSL2 já está habilitado nesta máquina (todas as distribuições aparecem em
`VERSION 2`), então o alerta antigo sobre conflito com o VirtualBox não se
aplica: não há nada a habilitar, e a convivência entre os dois já é a de hoje.

O caminho de contêiner foi exercitado de ponta a ponta em 29/10/2026, e o
resultado vale como evidência da portabilidade. Num `postgres:18` criado minutos
antes, vazio, a aplicação subiu no perfil `postgres` e o Flyway construiu o
esquema inteiro, com as sete migrações registradas com `success = t`, nenhuma linha
de SQL escrita para este banco. O `ddl-auto=validate` passou, o `DadosIniciais`
semeou um administrador, um evento e quatro inscrições, e uma segunda subida
contra o mesmo banco não repetiu nada: o Flyway reconheceu a versão 7 e seguiu.

O check-in também foi exercitado ali, e esse teste importa mais no PostgreSQL do
que no H2: o mesmo código lido duas vezes devolveu "já registrado", o contador
não subiu e a tela continuou atendendo. É a restrição `UNIQUE (inscricao_id)`
disparando e a transação própria do `RegistroDePresenca` absorvendo a violação,
no banco que aborta a transação inteira quando uma restrição estoura, e onde o H2
seria tolerante demais para expor um erro.

Com isso, o teste de integração com Testcontainers deixa de ter impedimento de
ambiente para o PI-II.

---

## Depois da nota: preparação para o PI-II

O PI-I foi apresentado em 02/12/2026. Entre a nota e a Sprint 1 do PI-II, o
projeto passou por uma revisão interna, com tudo coberto por testes: a suíte foi
de 34 para 79.

**Correções.** O fuso de Brasília virou uma constante única, `Fuso`, usada por
todo horário do sistema, inclusive dois pontos que tinham ficado sem fuso. Link
de evento ou de inscrição inexistente responde 404, numa página de erro própria
no lugar da Whitelabel do Spring. O e-mail da inscrição é gravado normalizado, e
duas inscrições simultâneas com o mesmo endereço recebem a recusa normal, e não
um erro 500. A confirmação confere se o código é do evento do link, e o
formulário público fecha quando as vagas acabam. O painel de portaria ganhou o
link de voltar, que leva o organizador à página do evento e o colaborador à
lista de eventos, porque a página do evento lhe daria 403.

**E-mail depois do commit, em segundo plano.** Ver "Nenhuma resposta revela quem
tem conta", em Decisões de arquitetura.

**Equipe de organização por evento** (migração V8). O papel saiu da conta e foi
para a equipe de cada evento, com um ou mais organizadores, e o acesso passou a
ser decidido por evento na cadeia de filtros. A V8 converteu os dados sem mudar o
acesso de ninguém: quem era organizador virou organizador de todos os eventos
existentes, e cada colaborador ficou nos eventos em que já estava.

**Cadastro público.** Qualquer pessoa cria a própria conta pela tela de entrada.
A conta só dá acesso depois que a pessoa abre o link enviado ao e-mail e define
a senha, o que confirma que o e-mail é dela.

**Propriedades de e-mail tipadas.** `portaria.email.*` passou a ser lida por um
record com `@ConfigurationProperties`, no lugar do JSON de metadados escrito à
mão. O modo virou enum: um valor digitado errado impede a subida com uma
mensagem que aponta a propriedade e lista os valores aceitos, e o modo `smtp`
sem `spring.mail.host` avisa o que falta, em vez de um genérico "nenhum
EnviadorDeEmail encontrado".

**A última vaga e o último organizador, sob concorrência.** A inscrição contava
os inscritos e depois gravava, e duas requisições simultâneas para a última vaga
passavam juntas: num teste com 12 envios ao mesmo tempo para um evento com 2
vagas, entraram 11. Agora a inscrição trava o evento (`SELECT ... FOR UPDATE`)
antes de contar, e as requisições do mesmo evento passam uma de cada vez; o
mesmo teste aceita exatamente 2. A mesma trava protege as outras regras que
contam e depois gravam: reduzir a capacidade na edição do evento, remover ou
rebaixar organizadores (o evento nunca fica sem nenhum) e incluir ou copiar
gente na equipe, onde a mesma pessoa incluída duas vezes ao mesmo tempo dava
erro 500 e agora recebe a recusa normal. `CapacidadeConcorrenteTest` e
`EquipeConcorrenteTest` disparam os pedidos simultâneos contra o banco de
verdade.

**Revisão externa.** Uma segunda leitura do código apontou, além das travas
acima, a tela de inscrição recusada mostrando "1 vagas restantes" logo acima de
"vagas esgotadas" (a página era montada antes da recusa e não era refeita), as
telas do organizador dentro do pacote `evento`, fechando um ciclo entre pacotes
que a documentação dizia não existir, e rotas da equipe sem teste de acesso
negado. Os três foram corrigidos, e as rotas ganharam teste.

**Segunda revisão, com o olho na internet.** O logout aceitava `GET`, e um link
ou uma imagem em outro site deslogaria quem abrisse a página; agora só `POST`
encerra a sessão. O CSV dos inscritos passou a neutralizar também tabulação e
retorno de carro no início dos campos. Os pontos que só pesam com o sistema no
ar (a conta padrão semeada, os links montados a partir do `Host` e o
certificado a cada subida) entraram no escopo da Sprint 1 do
[Plano do PI-II](docs/plano-pi-ii.md).

**Trocar o papel na equipe.** Colaborador vira organizador, e o contrário, sem
remover e incluir de novo: a função, a conta e o convite ficam como estão.
Rebaixar o único organizador é recusado, e quem rebaixa a si mesmo confirma
antes, porque perde a administração do evento na hora.

**Copiar equipe.** A equipe de um evento pode ser trazida para outro, com papel
e função de cada pessoa. A origem precisa ser um evento que quem copia também
organiza, e essa conferência é do serviço, porque o filtro só protege o evento
da URL.

---

## Backlog priorizado

Deliberadamente fora desta entrega. Cada item tem justificativa de domínio, não
é lista de desejos, e uma issue no GitHub. A ordem em que entram está no
[Plano do PI-II](docs/plano-pi-ii.md); a infraestrutura (#5), a integração
contínua (#16) e o Flyway (#6) são issues de implantação e manutenção, fora
desta tabela.

| Item | Por quê |
|---|---|
| **Cadastro na portaria** *(prioridade máxima)* (#1) | Inscrição tardia no dia do evento é prática comum, não exceção. Hoje quem chega sem inscrição não entra no sistema. |
| **Check-in por dia de evento** (#2) | Encontro de dois dias precisa distinguir quem veio no sábado de quem veio no domingo. Uma presença por inscrição não representa isso. |
| **Check-in coletivo** (#8) | Caravana chega com 12 pessoas; a fila não pode parar. |
| **Fila offline** (IndexedDB + código assinado por HMAC) (#4) | Encontro acontece em pátio e área rural, onde não há sinal confiável. |
| **QR code** (#3) | Camada sobre o código curto. Exige HTTPS: a câmera do navegador só funciona em contexto seguro. |
| **Limite de pedidos** (#9) | Cadastro e recuperação de senha mandam e-mail para o endereço digitado, sem limite, e o login aceita tentativas sem limite. Contas nunca confirmadas não dão acesso a nada, mas as mensagens chegam a quem não pediu. Limitar por origem é trabalho da implantação na AWS. |
| **Comprovante conforme o tipo de evento** (#10) | Certificado com carga horária (acadêmico), comprovante simples (cultural), nenhum. Variação por polimorfismo, não por condicional. |
| **Mostrar quem registrou cada entrada** (#11) | A coluna `registrado_por` de `check_in` é gravada a cada leitura e nunca exibida. Com vários operadores no portão, é o dado que responde "quem liberou esta pessoa?". |
| **Retenção de dados / LGPD** (#12) | Definir base legal e prazo de descarte dos dados pessoais coletados. |
| **API da portaria** (#14) | O app do operador não usa a sessão do navegador. Precisa de um contrato próprio, com token, para consultar códigos, registrar entradas e sincronizar a fila. |
| **App do operador** (#15) | Quem prefere app instalado ganha um, com a tela do portão funcionando sem rede e a leitura de QR pela câmera nativa. Mesmo servidor e mesmas regras da web. Android no PI-II; o iOS exige macOS e conta paga da Apple, e fica para depois sem reescrever código. |
