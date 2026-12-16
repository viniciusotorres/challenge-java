# Sistema de Configuração Distribuída

Mude a configuração de uma aplicação Spring Boot **sem reiniciá-la**.

Solução para o desafio [Distributed Configuration System](https://github.com/Sassine/challenges-hub/tree/main/java/dcs-distributed-configuration-system):
uma API central guarda as configurações, e um starter Spring Boot mantém os campos das aplicações atualizados.

```java
@ConfigValue(value = "demo.max-items", defaultValue = "10")
private volatile int maxItems;   // muda em tempo de execução
```

**Stack:** Java 17, Spring Boot 3.2 (Web, Data JPA, Security), PostgreSQL, Redis, Kafka, Quartz, Docker Compose, JUnit 5 e Mockito.

## O problema

Configuração dentro do pacote da aplicação (ou em variáveis de ambiente) exige novo deploy ou restart para mudar.
Aqui ela fica em um lugar só, organizada por **namespace + environment**, com histórico, e as aplicações recebem a mudança sozinhas.

## Arquitetura

```mermaid
flowchart LR
    Admin([Administrador]) -->|REST + Basic Auth| API[config-service-api]
    API --> PG[(PostgreSQL<br/>dados e histórico)]
    API --> Redis[(Redis<br/>cache)]
    API -->|evento após o commit| Kafka[[Kafka<br/>config-changes]]
    Kafka -->|tempo real| SDK
    subgraph App["Sua aplicação"]
        SDK[config-client-starter] --> Campos["campos @ConfigValue"]
    end
    SDK -->|leitura na subida e<br/>sincronização periódica| API
```

| Módulo | Papel |
|---|---|
| `config-contract` | O formato do evento Kafka, usado pelos dois lados |
| `config-service-api` | CRUD de namespaces, environments e configurações; publica os eventos |
| `config-client-starter` | SDK: autoconfiguração, `@ConfigValue`, cache local, consumidor Kafka, job Quartz |
| `config-demo-app` | Aplicação que usa o SDK |

**Três caminhos para o valor chegar**, do mais rápido ao mais seguro:

1. **Subida:** o SDK busca o valor na API. Se não conseguir, usa o `defaultValue`.
2. **Tempo real:** a API publica no Kafka e o SDK atualiza o campo.
3. **Rede de segurança:** o Quartz compara periodicamente o que há na API com o que está em memória, e cobre eventos perdidos e exclusões.

## Como rodar

Pré-requisito: Docker com Compose. Para rodar os testes, também o JDK 17.

1. Crie o arquivo de segredos e **preencha todos os campos** (ele não vai para o Git):

```powershell
Copy-Item .env.example .env
```

2. Suba tudo:

```powershell
docker compose up -d --build
```

3. Confira que os seis serviços estão `healthy`:

```powershell
docker compose ps
```

4. Veja a demonstração (Windows PowerShell). Ela cria configurações, altera valores, desliga e religa a API:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\demo.ps1
```

| Serviço | Endereço |
|---|---|
| API | http://127.0.0.1:8080 |
| App demo | http://127.0.0.1:8081/demo |

As portas só aceitam conexões da própria máquina. No Windows, prefira `127.0.0.1` a `localhost`, que tenta IPv6 primeiro e acrescenta cerca de 200 ms a cada chamada.

## API

Todas as rotas exigem Basic Auth. O usuário **admin** lê e escreve; o usuário **reader** (o dos SDKs) só lê.

| Método | Rota | Ação |
|---|---|---|
| POST | `/namespaces/create` | Cria namespace (`{"name":"demo"}`) |
| GET | `/namespaces/list` | Lista namespaces |
| POST | `/environment/create` | Cria environment (`{"name":"dev","namespaceId":"..."}`) |
| POST | `/data-config/create` | Cria configuração (`{"key":"...","value":"...","environmentId":"..."}`) |
| GET | `/data-config/{namespace}/{environment}/configs` | Lista, paginado |
| GET | `/data-config/{namespace}/{environment}/configs/{key}` | Busca uma |
| PUT | `/data-config/{namespace}/{environment}/configs/{key}` | Altera (o corpo é o novo valor, em texto) |
| DELETE | `/data-config/{namespace}/{environment}/configs/{key}` | Exclui |
| GET | `/data-config/{namespace}/{environment}/history` | Histórico |

## Usando o SDK em outra aplicação

Adicione a dependência `com.acme:spring-config-client-starter` e configure:

```properties
acme.config.client.application=demo                  # namespace
acme.config.client.profile=dev                       # environment
acme.config.client.server.base-url=http://127.0.0.1:8080
acme.config.client.server.username=${CONFIG_READER_USERNAME}
acme.config.client.server.password=${CONFIG_READER_PASSWORD}
acme.config.client.kafka.bootstrap-servers=localhost:29092
acme.config.client.sync.cron=0 */5 * * * ?           # padrão: a cada 5 minutos
```

## Testes

```powershell
.\mvnw.cmd clean verify
```

- Serviços da API com Mockito (criação, alteração, exclusão, duplicidade, publicação após o commit).
- Aplicação inteira com H2: autenticação, permissões, formato do JSON e histórico.
- **Contrato do evento:** a mensagem gerada pelo serializador da API é entregue ao consumidor do SDK.
- SDK: fallback com a API fora do ar, leitura paginada, `@ConfigValue` atualizando sem restart e o job Quartz.

## Decisões

- **Módulo de contrato compartilhado.** A versão anterior publicava `namespace/environment` e o SDK esperava `application/profile`, então toda atualização era ignorada. Com uma única classe, isso não se repete.
- **Evento só depois do commit.** Se a transação falhar, ninguém recebe um valor que não existe.
- **Um group id por instância no Kafka.** Com um grupo compartilhado, cada evento iria para apenas uma das cópias da aplicação.
- **Cache que não esquece.** Vencido o prazo, o SDK consulta a API de novo; se ela não responder, continua com o último valor.
- **"Não existe" é diferente de "não consegui perguntar".** Só um 404 da própria API apaga um valor; erro de rede não.
- **Usuário somente leitura para os SDKs.** Uma aplicação cliente comprometida não altera configurações.
- **Sem senhas no repositório.** A API não sobe sem as variáveis, e o Compose diz qual está faltando.
- **Quartz privado no SDK.** Não interfere em um Quartz que a aplicação cliente já use.

## Limitações conhecidas

- O cache do SDK fica só em memória. Uma aplicação **reiniciada** com a API fora do ar usa os `defaultValue`; um campo obrigatório sem padrão impede a subida.
- `@ConfigValue` funciona em campos, não em parâmetros de construtor nem em métodos. Não use campos `final`.
- Renomear namespace ou environment não é propagado às aplicações em execução.
- Valores são guardados sem criptografia, e a **API os escreve nos logs**. Não guarde segredos.
- Autenticação básica sem TLS, com dois usuários em memória. O reader enxerga todos os namespaces.
- Uma leitura na API leva cerca de 80 ms em uma máquina local, na maior parte pela verificação BCrypt da senha. A aplicação cliente lê do próprio campo, sem chamada de rede.
- O cache Redis da API não evita a consulta ao banco e usa o comando `KEYS`, que não escala.
- O esquema do banco é criado pelo Hibernate (`ddl-auto=update`), sem migrações versionadas.
- Ambiente de desenvolvimento: um broker Kafka e uma instância de cada serviço.
- Não passou por varredura de segurança dinâmica (DAST).
