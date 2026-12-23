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
| GET | `/restful/v2/domains/{domain}/nameservers` | `nameserver_list` do domínio |
| POST | `/restful/v2/domains/{domain}/register` | registra em memória e cria um pedido |
| POST | `/restful/v2/domains/{domain}/renew` | devolve nova `expiration_date` |
| PUT | `/restful/v2/domains/{domain}/nameservers` | guarda `nameserver_list` |
| PUT | `/restful/v2/domains/{domain}/parking` e `/domain_forwarding` | sucesso |
| GET/PUT/DELETE | `/restful/v2/domains/{domain}/dnssec` | lista vazia / sucesso |
| PUT | `/restful/v2/domains/{domain}/domain_lock` | sucesso |
| GET | `/restful/v2/domains/{domain}/transfer_auth_code` | `auth_code` fake |
| POST | `/restful/v2/domains/{domain}/transfer_in` | cria a transferência em memória; `200` sem `data` (`202` se ligado) |
| GET | `/restful/v2/domains/{domain}/transfer_status` | `domain_transfer_status_list`; `404` sem pedido em andamento |
| PUT | `/restful/v2/domains/{domain}/contacts` e `/privacy` | sucesso |
| GET | `/restful/v2/orders/{id}` | pedido único no formato do contrato (`order_status`, `order_status_item_list`) |
| GET | `/restful/v2/orders` | `order_list` em memória |
| POST | `/restful/v2/orders/{id}/cancel_transfer` e `/update_transfer_auth_code` | sucesso |
| POST/PUT/GET/DELETE | `/restful/v2/contacts[/{id}]` | contatos em memória |
| GET | `/restful/v2/accounts/info` | conta fake com saldo |

Domínios "tomados" por padrão: `example.com`, `example.net`, `google.com`, `taken.com`,
`openai.com`. Qualquer outro é considerado disponível e pode ser registrado.
Domínios premium: `premium.com` e `premium.net` (transferência sem `transfer_premium` responde `409`).

Erros seguem o contrato (`code`, `message` e `error.description`).

## Estado

Tudo é em memória e reinicia junto com o processo:

- domínios registrados;
- nameservers;
- pedidos;
- contatos;
- transferências de entrada.

## Controle de teste

Além do ciclo feliz, o stub deixa o teste dirigir o registrador:

```java
try (DynadotStubServer server = DynadotStubServer.start(new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
    // Resposta scriptada para a PRÓXIMA chamada que casar método + path (429, 5xx, atraso, corpo inválido)
    server.next("POST", "/restful/v2/domains/example.com/transfer_in", DynadotStubServer.Reply.rateLimited());
    server.next("GET", "/restful/v2/domains/example.com/transfer_status",
            DynadotStubServer.Reply.error(500, "Unexpected internal server error , please contact our support."));
    server.next("GET", "/restful/v2/domains/example.com", DynadotStubServer.Reply.raw(502, "<html>bad gateway</html>"));

    // Registro sob análise manual: register responde code 500 e cria o pedido
    server.setRegisterInvestigation(true);
    server.setTransferResponds202(true);

    // Requisições recebidas (método, path, query, corpo, X-Request-ID, assinatura)
    DynadotStubServer.RecordedRequest sent = server.lastRequest("POST", "/restful/v2/domains/example.com/transfer_in");

    // Estado: evolui o pedido ou a transferência sem reiniciar o stub
    server.completeOrder(1001);
    server.completeTransfer("example.com");          // domínio passa a pertencer à conta
    server.failTransfer("example.com", "Auth code is invalid");
}
```

| Recurso | Uso |
|---|---|
| `next(method, path, Reply)` | intercepta uma vez a próxima chamada que casar; `Reply.error`, `Reply.rateLimited()`, `Reply.raw(...)`, `.afterDelay(ms)` |
| `requests()`, `requests(method, path)`, `lastRequest(...)`, `clearRequests()` | o que o SDK realmente enviou |
| `setRegisterInvestigation(boolean)` | `register` responde `Domain requires further investigation: order created N.` |
| `setTransferResponds202(boolean)` | `transfer_in` responde `202 Accepted` |
| `setOrderStatus(id, status)`, `completeOrder(id)` | evolui um pedido de registro sob análise |
| `setTransferStatus`, `completeTransfer`, `failTransfer` | evolui a transferência mais recente do domínio |
| `isRegistered(domain)`, `latestOrderId()` | leitura do estado |

O `domain_info` devolve datas de registro/expiração, status `active`, lock `yes`, privacidade
`off` e nameservers padrão; é suficiente para os fluxos do cliente e dos consumidores.

