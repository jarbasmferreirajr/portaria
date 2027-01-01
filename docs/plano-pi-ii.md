# Plano do PI-II (2027.1)

O PI-I entregou o Portaria funcionando no computador do desenvolvedor: inscrição
pública, painel de portaria, equipe por evento e 75 testes. O PI-II leva o
sistema para onde ele vai ser usado de verdade, a internet e o portão do evento.

Este documento registra a direção do PI-II, o roteiro das sprints e a proposta
da Sprint 1 com a justificativa. As datas das sprints são definidas pelos
professores na planilha da turma; aqui as sprints seguem a **ordem**, não o
calendário.

---

## 1. A direção: um servidor, dois clientes

O Portaria passa a ter dois jeitos de ser usado, ao mesmo tempo:

- **Pelo navegador**, como hoje. Quem não quer instalar nada abre o link e usa.
  É o caminho do participante, que recebe o link público, e do organizador, que
  administra o evento no computador.
- **Por um app instalável**, para quem prefere ter o aplicativo no celular. O
  foco do app é o operador no portão, que precisa trabalhar mesmo sem sinal.

Os dois são **clientes do mesmo servidor**: as mesmas regras, o mesmo banco, a
mesma equipe por evento. Não são dois sistemas.

```mermaid
flowchart LR
    nav[Navegador<br/>telas do servidor, sessão]
    app[App do operador<br/>tela do portão local<br/>fila offline]
    subgraph nuvem [AWS]
        srv[Servidor Portaria<br/>regras, travas, restrições]
        bd[(PostgreSQL)]
    end

    nav -- HTTPS --> srv
    app -- HTTPS, API com token --> srv
    srv --> bd
```

**O que não muda.** A decisão de não ter SPA continua valendo para o sistema:
inscrição, administração e equipe seguem renderizadas no servidor, com htmx.
**Só a tela do portão vira um cliente local**, porque é a única que precisa
abrir e registrar entradas sem rede.

**Por que dois clientes.** Há quem não goste de instalar app e há quem confie
mais num app instalado; o sistema atende os dois sem duplicar regra. E o
modelo é, ele mesmo, o objeto de estudo: dois clientes falando com um servidor,
um deles às vezes desconectado, trazem para o projeto os problemas reais de
assincronia e de sistemas concorrentes e distribuídos.

**Android no PI-II, iOS depois.** O app do PI-II é entregue para Android, como
APK instalável; publicar na Play Store é opcional. O iOS fica fora do escopo
por três motivos práticos, e nenhum deles é técnico do projeto:

- o build para iOS exige o Xcode, que só roda em macOS, e o desenvolvimento é
  feito em Windows;
- publicar na App Store, ou mesmo distribuir para teste pelo TestFlight, exige a
  inscrição anual paga no programa de desenvolvedores da Apple;
- a revisão da Apple acrescenta um prazo que o projeto não controla, num
  semestre com datas fixas.

O Capacitor gera os dois a partir do mesmo código. Quando houver Mac e conta,
o app para iOS sai sem reescrever nada; quem usa iPhone, enquanto isso, usa a
web, que é a outra metade do modelo e funciona em qualquer aparelho.

---

## 2. O que esse modelo exige

Cada item abaixo é um problema que o PI-II precisa resolver, e não um detalhe
de implementação:

| Problema | Onde aparece | Como o Portaria resolve |
|---|---|---|
| **Uma só fonte da verdade** | Web e app registrando no mesmo evento | Quem decide é sempre o servidor. As travas e restrições únicas do PI-I passam a valer para os dois clientes sem mudar. |
| **Reenvio sem duplicar** | A rede cai no meio da sincronização e o app manda de novo | O check-in já é idempotente (`UNIQUE (inscricao_id)`); a API devolve "já registrado" em vez de erro. |
| **Dois horários** | Entrada lida offline às 20h e enviada às 22h | Guardar os dois: quando o aparelho leu e quando o servidor recebeu. A política para leituras do mesmo código em portões diferentes é decidida na Sprint 3 (ver "Cuidados já identificados"). |
| **Consistência eventual** | Sem rede, o app trabalha com a lista baixada antes | O app sabe dizer "não reconheço, pode ser inscrição nova" em vez de barrar; o código assinado por HMAC (backlog) deixa validar sem a lista. |
| **Autenticação sem sessão** | O app não usa o cookie de sessão do navegador | API com token, por operador. Cada entrada continua atribuída a quem leu. |
| **HTTPS** | Câmera do navegador e app falando com o servidor | Servidor público com certificado. É pré-requisito de quase tudo, e por isso vem primeiro. |

---

## 3. Roteiro das sprints

| Sprint | Tema | Issues | Por que nesta ordem |
|---|---|---|---|
| **1** | Fundação na nuvem | #5, #16 | Tudo depende de um servidor público com HTTPS: a câmera, o app e a própria demonstração final. É também a parte com mais incógnitas (custo, domínio, certificado), e é melhor descobri-las cedo. |
| **2** | API da portaria e cadastro no portão | #14, #11, #1 | O app precisa de um contrato antes de existir. O #11 decide como o operador fica gravado, e a API grava exatamente isso. O #1 é a prioridade máxima do domínio e entra cedo, na versão com rede. |
| **3** | Portão offline no navegador | #4, #3 | O coração do PI-II: fila local, sincronização, os dois horários. Feito como página independente (PWA), já funciona no navegador antes de existir app. A leitura de QR pela câmera entra aqui, na versão web. |
| **4** | App do operador (Android) | #15, #3 nativo | O Capacitor embrulha a mesma tela da Sprint 3, sem retrabalho, e troca a leitura da câmera pelo leitor nativo. iOS fica fora: ver a seção 1. |
| **5** | Domínio e fechamento | #2, #8, apresentação | Presença por dia e check-in coletivo completam o fluxo do portão. O resto da sprint é para o vídeo tutorial e os slides da apresentação. |

**Fora do roteiro, por enquanto:** #9 (limite de pedidos), #10 (comprovante por
tipo de evento) e #12 (LGPD) entram se sobrar tempo; o #6 (Flyway e
PostgreSQL 19) é manutenção e entra quando a ferramenta liberar.

**Os dois clientes estão na ordem certa.** Até a Sprint 3, tudo o que é
construído serve à web e ao app. Se o tempo apertar, a Sprint 4 pode encolher
sem deixar nada pela metade: a tela offline já funciona instalada como PWA.

### Cuidados já identificados

Pontos levantados em revisão do plano, para não serem descobertos tarde:

- **Sprint 2, segunda cadeia de segurança.** Hoje há uma só cadeia, com sessão,
  CSRF e redirecionamento para `/login`. A API precisa de outra, só para
  `/api/**` e avaliada antes: sem sessão, sem CSRF, respondendo 401 e 403 em
  JSON, e com CORS liberado só para a origem do app.
- **Sprint 2, o contrato já nasce com o dia.** A #2 (presença por dia) muda a
  unicidade do check-in de "uma por inscrição" para "uma por inscrição e dia".
  Se a API e a fila offline forem desenhadas sem o dia, a Sprint 5 quebra as
  duas. O campo `dia` entra no contrato desde a Sprint 2, mesmo opcional.
- **Sprint 2, um contrato de erro só.** As recusas de regra de negócio hoje são
  exceções aninhadas em cada serviço (`AlteracaoRecusada`, `InscricaoRecusada`,
  `InclusaoRecusada`, `OperacaoRecusada`, `TokenInvalido`), e cada controlador
  web as trata por conta própria. Para a API, elas ganham uma base comum e um
  `@RestControllerAdvice` que devolve sempre o mesmo formato de erro em JSON,
  para o app tratar qualquer recusa do mesmo jeito.
- **Sprint 3, política de conflito.** Hoje vale a primeira gravação
  (`UNIQUE (inscricao_id)`). Se uma leitura offline mais antiga chegar depois,
  as opções são atualizar o horário do registro existente ou manter um
  histórico de leituras; a escolha é da Sprint 3. Nos dois casos, com uma
  tolerância para o relógio do aparelho, que pode estar errado.
- **Sprint 3, as fichas de estilo num arquivo próprio.** Cores, espaços,
  tipografia e raios vivem hoje no começo do `app.css`. A tela offline precisa
  do mesmo visual sem carregar o resto das telas do servidor, então as fichas
  vão para um `tokens.css`, usado pelas duas. Assim a web e o app não mantêm
  duas paletas que podem divergir.

---

## 4. Sprint 1: Fundação na nuvem

### Objetivo

O Portaria no ar na AWS, com HTTPS, criado e destruído por Terraform a partir de
um repositório de infraestrutura como código, e com os testes rodando a cada
push no GitHub.

### Escopo

1. **Repositório de infraestrutura (#5)** com Terraform, separado do
   repositório da aplicação: ciclo de vida, permissões e histórico próprios.
2. **Arquitetura mínima**, decidida no início da sprint. As candidatas:

   | Opção | A favor | Contra |
   |---|---|---|
   | Uma instância EC2 com a aplicação e o PostgreSQL | Mais barata; um recurso só para ligar e desligar | Banco sem gerência; backup é por conta do projeto |
   | EC2 para a aplicação e RDS para o banco | Banco gerenciado, com snapshot | Um RDS parado volta a ligar sozinho depois de 7 dias, e o custo aparece sem ninguém usar |
   | Balanceador (ALB) com certificado gerenciado | HTTPS sem configurar nada no servidor | O balanceador cobra por hora enquanto existir, mesmo sem tráfego |

   A proposta é começar pela primeira, com o certificado emitido no próprio
   servidor, e trocar só se a sprint mostrar um motivo.

   Um cuidado vale para todas: cada `terraform apply` cria um IP público novo.
   Com um subdomínio gratuito que muda junto com o IP, cada subida emitiria um
   certificado novo, e o Let's Encrypt limita as emissões. As saídas são um
   domínio próprio barato, com o registro DNS atualizado pelo Terraform, ou o
   certificado guardado fora da instância; nos testes, o ambiente de
   homologação do Let's Encrypt, que não conta no limite.
3. **Ligar para usar, destruir depois.** A economia vem do próprio Terraform:
   `terraform apply` antes de um teste ou demonstração, `terraform destroy`
   depois. Os dados que precisam sobreviver ao destroy (o evento de
   demonstração) voltam por semente ou por backup, a decidir na sprint.
4. **Configuração de produção pelo ambiente:** perfil e credenciais em variáveis
   de ambiente, nunca no repositório.
5. **Alerta de custo** (AWS Budgets) criado pelo próprio Terraform, com aviso
   por e-mail antes de o voucher acabar.
6. **Nenhuma conta com senha pública.** Hoje o `DadosIniciais` roda em todo
   perfil fora dos testes e cria `admin@portaria.local` com a senha que está no
   README. Num banco novo na internet, isso seria uma porta aberta. A semente
   passa a depender de uma propriedade: ligada em `dev` e no `postgres` local,
   desligada em produção, onde o primeiro organizador se cadastra pela tela.
7. **Endereço do sistema fixo.** Os links dos e-mails (convite, cadastro,
   recuperação, comprovante) são montados a partir da requisição. Atrás de um
   proxy, sairiam com `http://`; e um `Host` forjado faria a vítima receber um
   link verdadeiro apontando para outro domínio. Em produção, os cinco
   controladores passam a usar uma propriedade fixa, `portaria.url-base`.
8. **Integração contínua (#16):** GitHub Actions rodando a suíte a cada push,
   duas vezes: no H2, como hoje, e contra um PostgreSQL de verdade, num
   container de serviço `postgres:19`. Hoje a compatibilidade com o PostgreSQL
   só é provada subindo o sistema na mão. Um cuidado: o perfil de teste fixa o
   driver do H2 (`spring.datasource.driver-class-name`), e trocar só a URL não
   basta; a linha sai, e o Spring Boot passa a detectar o driver pela URL. A
   implantação automática fica fora desta sprint.
9. **Documentação:** diagrama da infraestrutura no `arquitetura.md` e o passo a
   passo para subir e derrubar no README.

### Critérios de aceite

- `terraform apply` sobe tudo do zero, e o sistema responde em HTTPS, no
  celular, com login e check-in funcionando.
- O Flyway aplica todas as migrações no banco novo, sem SQL escrito para ele.
- `terraform destroy` remove tudo, e nada fica cobrando.
- O alerta de orçamento existe e já disparou um aviso de teste.
- Um banco novo em produção sobe sem nenhuma conta, e o primeiro organizador
  entra pelo cadastro público.
- Os links dos e-mails saem com `https://` e o domínio oficial, mesmo com um
  cabeçalho `Host` forjado na requisição.
- A suíte roda no GitHub Actions, no H2 e no PostgreSQL, e aparece verde no
  repositório.

### Fora da Sprint 1

API, app, offline e qualquer mudança de funcionalidade. A Sprint 1 entrega o
mesmo sistema do PI-I, só que no ar.

### Justificativa

- **É dependência de tudo.** A câmera do navegador só funciona com HTTPS, o app
  precisa de um servidor público para conversar, e a API da Sprint 2 precisa
  ser testada contra um servidor real.
- **Concentra o risco no começo.** Custo, domínio, certificado e rede são as
  partes com mais incógnitas do semestre. Descobri-las na Sprint 1 deixa as
  outras sprints só com o risco do próprio código.
- **O voucher tem validade.** Começar cedo aproveita o crédito no período em
  que mais se precisa de teste.
- **A apresentação final depende disso.** O sistema precisa estar no ar para o
  tutorial de 6 minutos, e de preferência num endereço que o professor consiga
  abrir no próprio celular.
- **Ajuda a resolver o aviso do Flyway (#6).** No servidor próprio, a versão do
  PostgreSQL é escolha do projeto: dá para usar uma que o Flyway já suporta
  oficialmente, sem depender do lançamento. E a CI com `postgres:19` mostra o
  aviso no log de cada execução: no dia em que ele sumir, a #6 pode ser fechada.

### Riscos

| Risco | Mitigação |
|---|---|
| Custo passar do voucher | Alerta de orçamento, destroy depois de cada uso, nada ligado sem motivo |
| Domínio e certificado | IP muda a cada subida: domínio próprio com DNS pelo Terraform, ou certificado guardado fora da instância; homologação do Let's Encrypt nos testes |
| Dados perdidos no destroy | Semente do evento de demonstração e backup antes de destruir |
| Sprint grande demais | A integração contínua é o item que sai primeiro, se faltar tempo |

### Demonstração

A avaliação tem sido por demonstração funcional, e a da Sprint 1 cabe em poucos
minutos: rodar o `terraform apply`, abrir o endereço HTTPS no celular, entrar e
registrar uma entrada, mostrar o alerta de orçamento e a suíte verde no GitHub,
e terminar com o `terraform destroy`.

---

## 5. Ao receber o calendário das sprints

Pendências para quando os professores divulgarem as datas de 2027.1:

- [ ] Criar no GitHub um milestone por sprint ("Sprint 1 · 2027.1" até
      "Sprint 5"), com a data de entrega de cada uma.
- [ ] Marcar cada issue com o milestone dela, seguindo o roteiro da seção 3.
- [ ] Conferir se o roteiro cabe no calendário e ajustar a ordem, se preciso.
