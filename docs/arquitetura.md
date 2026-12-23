# Arquitetura do Portaria

Cinco desenhos, cada um respondendo a uma pergunta diferente sobre o sistema.
Os diagramas são escritos em Mermaid, que o GitHub renderiza sozinho: são texto
versionado, com diff legível, e não acrescentam ferramenta nenhuma ao projeto.

Uma observação que evita um mal-entendido comum: **não há um desenho por perfil.**
Os perfis `dev`, `test` e `postgres` compartilham o mesmo código, as mesmas
camadas e o mesmo fluxo, e muda apenas quem responde na ponta do `DataSource`.
Isso está no diagrama 4, e é tudo o que há para dizer a respeito.

---

## 1. Check-in, do dedo do operador ao banco e de volta

É o caminho mais importante do sistema e o que concentra as decisões técnicas
da entrega.

```mermaid
sequenceDiagram
    autonumber
    actor Op as Operador
    participant Nav as Navegador com htmx
    participant Sec as Spring Security
    participant Ctr as ControladorDeCheckIn
    participant Srv as ServicoDeCheckIn
    participant Reg as RegistroDePresenca
    participant BD as Banco

    Op->>Nav: digita o código e confirma
    Nav->>Sec: POST /eventos/ID/checkin
    Sec->>Sec: sessão válida
    Sec->>BD: esta pessoa está na equipe DESTE evento?
    Sec->>Ctr: libera a requisição
    Ctr->>Srv: registrarPorCodigo
    Srv->>Srv: normalizar para maiúsculas, sem espaços nem hifens
    Srv->>BD: busca a inscrição pelo código
    alt código inexistente ou de outro evento
        Srv-->>Ctr: naoEncontrado, com dica de leitura quando possível
    else inscrição já tem presença
        Srv->>BD: busca o check-in da inscrição
        Srv-->>Ctr: jaPresente, com a hora da entrada
    else caminho normal
        Srv->>Reg: gravar, em transação NOVA
        Reg->>BD: INSERT em check_in
        alt restrição UNIQUE aceita
            BD-->>Reg: gravado
            Reg-->>Srv: check-in criado
            Srv-->>Ctr: liberado
        else corrida com outro portão
            BD-->>Reg: viola UNIQUE inscricao_id
            Reg-->>Srv: DataIntegrityViolationException
            Srv->>BD: reconsulta a presença que o outro gravou
            Srv-->>Ctr: jaPresente
        end
    end
    Ctr->>BD: contadores e últimas entradas
    Ctr-->>Nav: devolve só o fragmento do painel
    Nav->>Nav: hx-swap troca apenas o bloco painel
    Nav->>Op: cor, ícone, texto e aviso sonoro
```

**Quatro pontos deste diagrama costumam virar pergunta de banca.**

**A autorização é por evento, e acontece antes do controlador.** Uma conta,
sozinha, não dá acesso a evento nenhum: o papel de cada pessoa, organizador ou
colaborador, é da equipe de cada evento. A cadeia de filtros do Spring Security
lê o id da URL e pergunta à equipe daquele evento se a pessoa está nela, por
meio de `AcessoAosEventos`. A portaria aceita qualquer membro da equipe; o
resto de `/eventos/{id}` aceita só organizador. Sem isso, qualquer pessoa
autenticada trocaria o número na URL e abriria o evento de outra equipe, que é
a falha mais comum em sistemas com controle de acesso só por papel. Até a
versão do PI-I, a checagem do vínculo ficava no controlador da portaria;
decidida no filtro, num lugar só, ela cobre também as rotas que ainda não
existem.

**A idempotência tem duas camadas, e a segunda é a que importa.** A consulta
prévia (`inscrição já tem presença?`) resolve o caso comum e dá uma resposta
boa ao operador. Ela sozinha, porém, seria um *check-then-act*: entre a
consulta e a gravação cabe outro operador, em outro portão, lendo o mesmo
código. Quem fecha essa janela é a restrição `UNIQUE (inscricao_id)` no banco,
e é por isso que o ramo "corrida com outro portão" existe no desenho.

**A transação nova não é preciosismo.** Quando a restrição dispara, o
PostgreSQL marca a transação corrente como *rollback-only*: qualquer comando
seguinte falha até alguém dar rollback. Se o `try/catch` estivesse dentro da
mesma transação, a reconsulta logo abaixo também morreria, e a fila pararia. O
`RegistroDePresenca` existe como componente separado só para carregar o
`REQUIRES_NEW`: assim a violação acontece numa transação descartável e o
serviço continua atendendo. **Este comportamento é do PostgreSQL; o H2 é mais
tolerante.** É a razão de o perfil `postgres` ser o de trabalho.

**O controlador devolve um fragmento, não uma página.** O htmx troca apenas o
bloco do painel, então o operador não perde o foco do campo nem a posição da
tela entre uma pessoa e outra. E o mesmo endereço responde a um POST comum: com
JavaScript desligado, o navegador simplesmente renderiza o fragmento. A portaria
não para de funcionar por causa do front-end.

---

## 2. Modelo de dados

Seis tabelas. As restrições estão desenhadas porque, neste projeto, elas
carregam regra de negócio, não são detalhe de implementação.

```mermaid
erDiagram
    EVENTO ||--o{ INSCRICAO : recebe
    INSCRICAO ||--o| CHECK_IN : "gera no máximo um"
    EVENTO ||--o{ MEMBRO_EQUIPE : "tem na equipe"
    USUARIO ||--o{ MEMBRO_EQUIPE : "atua em"
    USUARIO ||--o{ TOKEN_RECUPERACAO_SENHA : solicita

    EVENTO {
        bigint id PK
        varchar nome
        varchar local_evento
        timestamp inicio
        timestamp fim
        integer capacidade "CHECK maior que zero"
        varchar identificador_publico UK "vira o link público"
        timestamp encerrado_em "nulo enquanto aberto"
        timestamp criado_em
    }

    INSCRICAO {
        bigint id PK
        bigint evento_id FK
        varchar nome
        varchar email "UK composta com evento_id"
        varchar telefone
        varchar motoclube
        varchar cidade
        varchar codigo UK "6 caracteres, único no sistema"
        timestamp criado_em
    }

    CHECK_IN {
        bigint id PK
        bigint inscricao_id FK "UK, uma presença por inscrição"
        timestamp registrado_em
        varchar registrado_por "operador que liberou"
    }

    USUARIO {
        bigint id PK
        varchar nome
        varchar email UK "identificador de login"
        varchar senha_hash "BCrypt"
        boolean ativo
        boolean acesso_definido "falso até a pessoa criar a senha"
        varchar telefone
        varchar endereco
        varchar site
        timestamp criado_em
    }

    MEMBRO_EQUIPE {
        bigint id PK
        bigint evento_id FK "UK composta com usuario_id"
        bigint usuario_id FK
        varchar papel "ORGANIZADOR ou COLABORADOR, neste evento"
        varchar funcao "portaria, kit, financeiro: texto livre"
        timestamp criado_em
    }

    TOKEN_RECUPERACAO_SENHA {
        bigint id PK
        bigint usuario_id FK
        varchar token_hash UK "SHA-256, nunca o token em claro"
        timestamp criado_em
        timestamp expira_em
        timestamp usado_em "nulo enquanto não usado"
    }
```

**Quatro restrições fazem trabalho de regra de negócio.**

`UNIQUE (inscricao_id)` em `check_in` é a idempotência do sistema inteiro,
escrita onde a concorrência de fato acontece.

`UNIQUE (codigo)` em `inscricao` é único no sistema, não por evento. É o que
permite ao operador digitar só o código, sem antes escolher o evento numa lista,
e o controlador confere depois se o código pertence *a este* evento.

`UNIQUE (evento_id, email)` impede a mesma pessoa de se inscrever duas vezes no
mesmo evento, e permite que se inscreva em outros.

`UNIQUE (evento_id, usuario_id)` em `membro_equipe` diz que o papel é por
evento: quem trabalhou na edição de março não continua com acesso à de
setembro, e a mesma pessoa pode organizar um evento e colaborar em outro. Até a
V7, o papel ficava na conta, e todo organizador administrava todos os eventos;
a V8 levou o papel para a equipe de cada evento.

E duas colunas guardam decisões de segurança. `token_hash` guarda o SHA-256 do
token, nunca o token em claro: se o banco vazar, os links de recuperação não
servem para nada, pelo mesmo motivo que senha não se guarda em texto puro.
`usado_em` torna o token de uso único sem apagar a linha, o que deixa rastro de
quando o acesso foi recuperado.

---

## 3. Camadas e dependências entre pacotes

Monolito modular: um pacote por domínio, e as setas importam tanto quanto as
caixas.

```mermaid
flowchart TD
    subgraph pac_evento [evento]
        evt[Evento<br/>ServicoDeEventos]
        ci([ContagemDeInscritos<br/>interface])
        ec([EquipesDosEventos<br/>interface])
    end

    conf[configuracao<br/>segurança, dados iniciais]
    org[organizacao<br/>telas do organizador]
    chk[checkin]
    ins[inscricao]
    usr[usuario]
    eml[email]

    org --> evt
    org --> ins
    org --> chk
    chk --> ins
    chk --> evt
    ins --> evt
    ins --> usr
    usr --> evt
    conf --> usr
    conf --> evt
    conf --> ins
    ins --> eml
    usr --> eml

    ins -. implementa .-> ci
    usr -. implementa .-> ec
```

**O pacote `evento` não aponta para ninguém, e isso foi construído.** Ele
precisa saber quantas pessoas se inscreveram e quem está na equipe de cada
evento, duas informações que vivem em `inscricao` e `usuario`. O caminho
ingênuo seria `evento` importar os dois, e aí surgiria o ciclo
`inscricao → evento → inscricao`.

A saída é inversão de dependência: **a interface é declarada no pacote que
precisa da informação**, não no que a produz. `ContagemDeInscritos` e
`EquipesDosEventos` moram em `evento`; quem as implementa são
`ContagemDeInscritosPorRepositorio`, em `inscricao`, e
`EquipesPorRepositorio`, em `usuario`. As setas de implementação
apontam para dentro de `evento`, e o ciclo não existe.

**As telas do organizador moram em `organizacao`, e não em `evento`.** A página
do evento junta três domínios: os dados do evento, a lista de inscritos e o
momento de entrada de cada um. Enquanto `ControladorDeEventos` morava em
`evento`, o pacote apontava para `inscricao` e `checkin`, que já apontam para
ele, e havia ciclo. Num pacote próprio, ele faz o papel de
`configuracao`: conhece as peças, e nenhuma delas o conhece.

**O pacote `email` é folha de propósito.** Ele nasceu dentro de `usuario`, onde
foi usado primeiro, na recuperação de senha e no convite. Quando a inscrição
passou a mandar o código por e-mail, o envio foi para um pacote sem dependência
nenhuma: quem precisa enviar, importa `email`, e `email` não importa ninguém.

**`inscricao` aponta para `usuario` num único ponto.** `ServicoDeInscricoes` usa
`Usuario.normalizarEmail` para gravar o e-mail na mesma forma canônica da conta,
que é o que faz a restrição única do banco funcionar. A seta é de mão única:
`usuario` não importa `inscricao`, e o grafo continua sem ciclo.

**`configuracao` aponta para todo mundo e ninguém aponta para ele.** É onde
moram a cadeia de filtros do Spring Security e o semeador de dados iniciais,
código de montagem, que por natureza conhece as peças sem ser conhecido por
elas.

---

## 4. Perfis e fornecedores de banco

Este é o desenho que substitui "um diagrama por perfil". A aplicação é a mesma
nos três; o que muda é quem atende na outra ponta.

```mermaid
flowchart LR
    app[Aplicação Portaria<br/>mesmo código, mesmo jar]
    ds[(DataSource)]

    app --> ds

    ds -->|perfil dev| h2f[(H2 em arquivo<br/>./data/portaria<br/>sobrevive a reinícios)]
    ds -->|perfil test| h2m[(H2 em memória<br/>nasce e morre<br/>com os testes)]
    ds -->|perfil postgres| pg[(PostgreSQL<br/>localhost porta 5432<br/>banco portaria)]

    pg --- clu[Cluster próprio<br/>iniciado à mão<br/>dados sobrevivem às sessões]
    pg --- doc[Contêiner Docker<br/>imagem postgres 19<br/>dados morrem no docker rm]
```

**O perfil diz o que a aplicação procura; quem fornece aquilo é outra coisa.**
O `application-postgres.properties` pede um PostgreSQL naquele endereço, com
banco, usuário e senha `portaria`. Ele não tem como saber se quem respondeu foi
o cluster instalado na máquina ou um contêiner.

Isso foi verificado em 29/10/2026: o mesmo perfil, o mesmo comando e a mesma
configuração subiram contra um `postgres:18` em contêiner criado minutos antes,
vazio. O Flyway construiu as sete migrações do zero, o `ddl-auto=validate`
passou e o check-in funcionou, inclusive o caminho da leitura repetida. Nenhuma
linha de SQL ou de Java foi escrita para aquele banco.

Repetido em 04/12/2026 contra um `postgres:19`, depois de o projeto trocar de
versão de banco: mesmo perfil, mesmo comando, as sete migrações construídas do
zero e o `ddl-auto=validate` passando. A troca de versão não exigiu uma linha de
SQL nova.

Cluster e contêiner disputam a porta 5432, então vale um por vez. A escolha é
sobre os dados: o cluster os mantém entre sessões, o contêiner os descarta no
`docker rm`. Para desenvolver ao longo de dias, cluster. Para provar que o
esquema nasce correto do nada, contêiner.

---

## 5. Inscrição pública, do link ao código

O outro ciclo de vida do sistema: como uma pessoa entra na lista antes do dia do
evento.

```mermaid
sequenceDiagram
    autonumber
    actor P as Participante
    participant Nav as Navegador
    participant Ctr as ControladorInscricaoPublica
    participant Srv as ServicoDeInscricoes
    participant Ger as GeradorDeCodigo
    participant BD as Banco
    participant Cmp as ComprovanteDeInscricao
    participant Cx as CaixaDeSaida
    participant Eml as EnviadorDeEmail

    P->>Nav: abre o link público /e/identificador
    Nav->>Ctr: GET do formulário
    Ctr-->>Nav: formulário, sem login
    P->>Nav: preenche e envia
    Nav->>Ctr: POST

    rect rgb(230, 240, 255)
        Note over Ctr,BD: uma transação
        Ctr->>Srv: inscrever
        Srv->>BD: SELECT evento FOR UPDATE
        BD-->>Srv: evento travado até o commit
        Srv->>BD: evento aberto? dentro da capacidade? e-mail novo?
        Srv->>Ger: gerar código de 6 caracteres
        Ger-->>Srv: sem 0, O, 1, I nem L
        Srv->>BD: INSERT em inscricao
        BD-->>Srv: inscrição salva, ou violação de uk_inscricao_evento_email
        Note over Srv: a violação vira a recusa normal<br/>"e-mail já inscrito", não erro 500
    end

    Ctr->>Cmp: enviar comprovante, FORA da transação
    Cmp->>Cx: postar a mensagem
    Ctr-->>Nav: redirect para /e/identificador/confirmado/CODIGO
    Nav->>P: mostra o código na tela
    Cx-)Eml: em segundo plano: modo log ou smtp
    Note over Cx,Eml: falha aqui vira aviso no log<br/>a inscrição já está salva
```

**A capacidade é conferida com o evento travado.** Contar os inscritos e depois
gravar seria um *check-then-act*: duas pessoas enviando o formulário no mesmo
instante para a última vaga contariam o mesmo número e entrariam as duas. A
trava (`SELECT ... FOR UPDATE`) põe as inscrições do mesmo evento em fila; a
segunda conta depois que a primeira gravou. Num teste com 12 envios simultâneos
para 2 vagas, sem a trava entraram 11; com ela, exatamente 2. O e-mail repetido
tem uma proteção a mais, a restrição única do banco, porque é gravado
normalizado. A mesma trava protege a redução de capacidade na edição do evento
e todas as alterações da equipe.

**O e-mail sai de dentro da transação de propósito.** Entrega de e-mail depende
de rede e de um servidor que não é nosso; é a parte mais frágil do caminho. Se
ela estivesse na mesma transação, uma caixa de entrada indisponível desfaria uma
inscrição que já era válida, e a pessoa, de pé no formulário, veria um erro sem
causa aparente. Fora da transação, a falha vira um aviso no log e o participante
continua com o código na tela, que é o que de fato o faz entrar no evento.

**E a resposta não espera a entrega.** O comprovante só posta a mensagem na
`CaixaDeSaida`, que entrega numa linha de execução própria: um SMTP lento não
atrasa a tela de confirmação. A recuperação de senha e o convite para a equipe
usam o mesmo caminho, com uma regra a mais: a entrega espera o commit da
transação que gerou o token, e não acontece se ela for desfeita. Nesses dois
fluxos, o segundo plano também é questão de segurança. Com o SMTP dentro da
requisição, pedir a recuperação para um e-mail com conta demorava mais, e dava
erro 500 quando o servidor de e-mail caía, enquanto um e-mail sem conta
respondia na hora. Essa diferença bastava para descobrir quem tinha conta.

**A tela é a entrega principal; o e-mail é a cópia.** Por isso o `redirect` leva
a uma página que mostra o código, e não a uma mensagem do tipo "confira seu
e-mail".

**O gerador exclui `0`, `O`, `1`, `I` e `L`.** Sob chuva, no escuro e com fila
andando, um caractere ambíguo custa mais tempo que um código um pouco maior. E
essa decisão volta no check-in: quando o operador digita um código contendo um
desses caracteres, o sistema sabe que houve erro de leitura e diz onde procurar,
em vez de um "não encontrado" seco.
