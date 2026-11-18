# dynadot4j-stub

Fake HTTP em memória da API REST v2 da Dynadot, para testes automatizados e desenvolvimento
local do [`dynadot4j`](../dynadot4j).

> **Somente teste.** Aceita qualquer credencial, não cobra nada e não fala com a Dynadot.
> Nunca exponha o processo fora da máquina de desenvolvimento.

## Rodar

```bash
mvn -pl dynadot4j-stub -am package
java -jar dynadot4j-stub/target/dynadot4j-stub.jar --port 9006
```

No repositório Maven, o artefato `dynadot4j-stub` é thin (para dependência de teste) e o
executável é publicado como `dynadot4j-stub-<versão>-standalone.jar` (classifier `standalone`).

Opções: `--host` (default `127.0.0.1`), `--port` (default `9006`, `0` = livre), `--quiet`,
`--allow-remote` (bind fora de loopback; use com consciência), `--help`.

## Usar com o SDK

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

Ou embutido em testes, com porta livre e shutdown automático:

```java
try (DynadotStubServer server = DynadotStubServer.start()) {
    // use server.baseUrl() no endpointUrl
}
```

## Endpoints

| Método | Rota | Comportamento |
|---|---|---|
| GET | `/restful/v2/domains/bulk_search` | disponibilidade + `price_list` para `domain_name_list` |
| GET | `/restful/v2/domains/{domain}/search` | resultado individual |
| GET | `/restful/v2/domains/{domain}/suggestion_search` | sugestões a partir de `tlds` |
| GET | `/restful/v2/domains/get_tld_price` | tabela de TLDs (página 1; página 2+ vazia) |
| GET | `/restful/v2/domains/{domain}` | `domain_info` de domínio conhecido |
| POST | `/restful/v2/domains/{domain}/register` | registra em memória e cria um pedido |
| POST | `/restful/v2/domains/{domain}/renew` | devolve nova `expiration_date` |
| PUT | `/restful/v2/domains/{domain}/nameservers` | guarda os nameservers |
| PUT | `/restful/v2/domains/{domain}/parking` e `/domain_forwarding` | sucesso |
| GET/PUT/DELETE | `/restful/v2/domains/{domain}/dnssec` | lista vazia / sucesso |
| PUT | `/restful/v2/domains/{domain}/domain_lock` | sucesso |
| GET | `/restful/v2/domains/{domain}/transfer_auth_code` | `auth_code` fake |
| PUT | `/restful/v2/domains/{domain}/contacts` e `/privacy` | sucesso |
| GET | `/restful/v2/orders/{id}` e `/orders` | pedido(s) em memória |
| POST/PUT/GET/DELETE | `/restful/v2/contacts[/{id}]` | contatos em memória |
| GET | `/restful/v2/accounts/info` | conta fake com saldo |

Domínios "tomados" por padrão: `example.com`, `example.net`, `google.com`, `taken.com`,
`openai.com`. Qualquer outro é considerado disponível e pode ser registrado.

## Estado

Tudo é em memória e reinicia junto com o processo:

- domínios registrados;
- nameservers;
- pedidos;
- contatos.

O `domain_info` devolve datas de registro/expiração, status `active`, lock `yes`, privacidade
`off` e nameservers padrão; é suficiente para os fluxos do cliente e dos consumidores.

