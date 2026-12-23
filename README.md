<div style="display: flex; gap: 10px;">

[![status-badge](https://woodpecker.internal.hyperpowered.net/api/badges/21/status.svg?events=cron&workflow=Compatibility)](https://woodpecker.internal.hyperpowered.net/repos/21)
[![status-badge](https://woodpecker.internal.hyperpowered.net/api/badges/21/status.svg)](https://woodpecker.internal.hyperpowered.net/repos/21)
[![](https://img.shields.io/badge/HyperPowered-Use%20the%20official%20repository-yellow?color=%23279BF8&cacheSeconds=3600)](https://maven.dev.hyperpowered.net/#/releases/balbucio/dynadot4j/dynadot4j/)
</div>

# Dynadot4j

This is a basic SDK that implements the [Dynadot API](https://www.dynadot.com/domain/api-document). Still under
development.

> **Important:** Use with caution in production; some features may not yet have been tested.

## Modules

| Module | Coordinates | O que é |
|---|---|---|
| `dynadot4j` | `balbucio.dynadot4j:dynadot4j` | SDK/cliente da API (artefato original, sem mudança de coordenadas) |
| `dynadot4j-stub` | `balbucio.dynadot4j:dynadot4j-stub` | Fake HTTP em memória da API, para testes e desenvolvimento local |

O artefato `dynadot4j-stub` é thin: use como dependência de teste e chame
`DynadotStubServer.start()`. O jar executável é publicado com o classifier
`standalone` (`dynadot4j-stub-<versão>-standalone.jar`); o build local também
deixa `dynadot4j-stub/target/dynadot4j-stub.jar` pronto para `java -jar`.

```bash
mvn test                       # unitários dos dois módulos
mvn -pl dynadot4j package      # jar do SDK
mvn -pl dynadot4j-stub -am package # jar executável do stub (target/dynadot4j-stub.jar)
```

## Testing with the built-in stub

O `dynadot4j-stub` sobe a API REST v2 falsa em `127.0.0.1:9006` (configurável). Ele aceita
qualquer credencial, mantém domínios/pedidos/contatos em memória e **não fala com a Dynadot**.
Use somente em testes/desenvolvimento.

```bash
java -jar dynadot4j-stub/target/dynadot4j-stub.jar --port 9006
```

Aponte o cliente para o stub:

```java
DynadotConfig config = DynadotConfig.builder()
        .apiKey("stub")
        .apiSecret("stub")
        .priceLevel(AccountPriceLevel.REGULAR)
        .endpointUrl("http://localhost:9006")
        .executorService(executor)
        .build();

Dynadot dynadot = new Dynadot(config);
```

Em testes, prefira o modo embutido (porta livre e `close()` garantido):

```java
try (DynadotStubServer server = DynadotStubServer.start()) {
    // endpointUrl(server.baseUrl())
}
```

Cobertura inicial: `bulk_search`, `search`, `suggestion_search`, `get_tld_price`, `register`,
`renew`, info do domínio, `nameservers`, parking/forwarding, DNSSEC, lock, `transfer_auth_code`,
CNNIC privacy (incluindo renovação automática), `set_for_sale`, `get_listings` (com filtros de
TLD/tamanho), watchlist (adicionar, listar, consultar, atualizar, ativar/desativar e remover),
contatos (incluindo KYC), pedidos (no formato do contrato oficial), conta, remoção de domínio de
outro registrador e transferência de entrada (`transfer_in`, `transfer_status`, `cancel_transfer`).
Para testes de consumidores, o stub grava as requisições recebidas e aceita respostas
scriptadas (`next(...)`: 429, 5xx, atraso, corpo inválido), além de modelar o pedido de
registro sob análise manual. O estado é resetado a cada processo. Para adicionar um endpoint novo, implemente a rota e um teste que use o
cliente real — o teste quebra se o contrato do SDK mudar.

> O stub escuta em loopback por padrão. `--allow-remote` existe apenas para cenários explícitos
> (ex.: container), e o processo imprime um banner de aviso.
