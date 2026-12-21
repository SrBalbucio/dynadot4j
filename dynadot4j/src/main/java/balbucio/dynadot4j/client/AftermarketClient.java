package balbucio.dynadot4j.client;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.action.DomainForSale;
import balbucio.dynadot4j.exception.InvalidDomainException;
import balbucio.dynadot4j.model.AuctionDetailsResponse;
import balbucio.dynadot4j.model.AuctionItemDetails;
import balbucio.dynadot4j.model.ListingListResponse;
import balbucio.dynadot4j.model.OpenAuctionListResponse;
import lombok.NonNull;
import org.jetbrains.annotations.Nullable;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

/**
 * Cliente da API de aftermarket (leilões) da Dynadot.
 *
 * <p>Endpoints cobertos (RESTful v2):
 * <ul>
 *     <li>{@code get_auction_details} -> {@code GET /restful/v2/aftermarket/auctions/{domain_name}?currency=USD}</li>
 *     <li>{@code get_open_auctions} -> {@code GET /restful/v2/aftermarket/auctions/open}</li>
 *     <li>{@code place_auction_bid} -> {@code POST /restful/v2/aftermarket/auctions/bids/{domain_name}}</li>
 *     <li>{@code get_listings} -> {@code GET /restful/v2/aftermarket/listings}</li>
 *     <li>{@code set_for_sale} -> {@code PUT /restful/v2/aftermarkets/domains/{domain_name}/for_sales}</li>
 *     <li>{@code delete_other_registrar_domain} -> {@code DELETE /restful/v2/aftermarket/other_registrar/domains/{domain_name}}</li>
 * </ul>
 */
public class AftermarketClient extends Client {

    public AftermarketClient(Dynadot dynadot) {
        super(dynadot);
    }

    /**
     * Recupera os detalhes de um leilão.
     *
     * @param domainName domínio do leilão
     * @param currency   moeda (ex.: USD, BRL). Se nulo, usa USD.
     * @return detalhes do leilão numa promessa
     */
    public Future<AuctionItemDetails> getAuctionDetails(@NonNull String domainName, @Nullable String currency) {
        if (domainName.isEmpty()) throw new InvalidDomainException(domainName);
        if (currency == null) currency = "USD";

        return requester.get(getPath("auctions/" + domainName + "?currency=" + currency.toUpperCase()))
                .thenApply(response -> response.asClazz(gson, AuctionDetailsResponse.class).getAuctionItemDetails());
    }

    public Future<AuctionItemDetails> getAuctionDetails(@NonNull String domainName) {
        return getAuctionDetails(domainName, "USD");
    }

    /**
     * Lista os leilões abertos do aftermarket.
     *
     * <p>Contrato: {@code GET /restful/v2/aftermarket/auctions/open} com
     * {@code currency}, {@code page} e {@code page_size} obrigatórios.
     *
     * @param currency moeda dos valores (ex.: USD, BRL)
     * @param page     índice da página, começando em 1
     * @param pageSize itens por página (1 a 100)
     * @return página de leilões abertos numa promessa
     */
    public Future<OpenAuctionListResponse> getOpenAuctions(@NonNull String currency, int page, int pageSize) {
        return getOpenAuctions(currency, null, null, page, pageSize, null, null);
    }

    /**
     * Lista os leilões abertos do aftermarket com filtros opcionais.
     *
     * <p>Contrato: {@code GET /restful/v2/aftermarket/auctions/open}. O filtro
     * {@code is_pre_auction} foi adicionado ao contrato v2: {@code true} traz pré-leilões
     * de ename/westcn/nameslink sem lances; {@code false} exclui esses casos já com lance;
     * omitido não aplica filtro.
     *
     * @param currency      moeda (ex.: USD, BRL)
     * @param auctionTypes  tipos de leilão separados por vírgula (opcional)
     * @param isPreAuction  filtro de pré-leilão (opcional)
     * @param page          índice da página, começando em 1
     * @param pageSize      itens por página (1 a 100)
     * @param sort          ordenação (opcional: {@code revenue_asc}/{@code revenue_desc})
     * @param hasBids       filtra por leilões com/sem lances (opcional)
     * @return página de leilões abertos numa promessa
     */
    public Future<OpenAuctionListResponse> getOpenAuctions(@NonNull String currency,
                                                           @Nullable List<String> auctionTypes,
                                                           @Nullable Boolean isPreAuction,
                                                           int page, int pageSize,
                                                           @Nullable String sort,
                                                           @Nullable Boolean hasBids) {
        if (currency.isEmpty()) throw new IllegalArgumentException("currency is required.");
        if (page < 1) throw new IllegalArgumentException("page must start at 1.");
        if (pageSize < 1 || pageSize > 100) {
            throw new IllegalArgumentException("page_size must be between 1 and 100.");
        }

        List<String> params = new ArrayList<>();
        params.add("currency=" + currency.toUpperCase());
        if (auctionTypes != null && !auctionTypes.isEmpty()) {
            params.add("auction_types=" + String.join(",", auctionTypes));
        }
        if (isPreAuction != null) params.add("is_pre_auction=" + isPreAuction);
        params.add("page_size=" + pageSize);
        params.add("page=" + page);
        if (sort != null) params.add("sort=" + sort);
        if (hasBids != null) params.add("has_bids=" + hasBids);

        return requester.get(getPath("auctions/open") + "?" + String.join("&", params))
                .thenApply(response -> response.asClazz(gson, OpenAuctionListResponse.class));
    }

    /**
     * Dá um lance num leilão.
     *
     * @param domainName domínio do leilão
     * @param bidAmount  valor do lance
     * @param currency   moeda (ex.: USD). Se nulo, usa USD.
     * @param isBackorderAuction se é leilão de backorder (opcional)
     * @return detalhes atualizados do leilão numa promessa
     */
    public Future<AuctionItemDetails> placeAuctionBid(@NonNull String domainName, double bidAmount,
                                                      @Nullable String currency,
                                                      @Nullable Boolean isBackorderAuction) {
        if (domainName.isEmpty()) throw new InvalidDomainException(domainName);
        if (currency == null) currency = "USD";

        JSONObject body = new JSONObject()
                .put("bid_amount", bidAmount)
                .put("currency", currency.toUpperCase());
        if (isBackorderAuction != null) body.put("is_backorder_auction", isBackorderAuction);

        return requester.post(getPath("auctions/bids/" + domainName), body.toString())
                .thenApply(response -> response.asClazz(gson, AuctionDetailsResponse.class).getAuctionItemDetails());
    }

    public Future<AuctionItemDetails> placeAuctionBid(@NonNull String domainName, double bidAmount,
                                                      @Nullable String currency) {
        return placeAuctionBid(domainName, bidAmount, currency, null);
    }

    /**
     * Lista os anúncios públicos do marketplace da Dynadot.
     *
     * <p>Contrato: {@code GET /restful/v2/aftermarket/listings} com
     * {@code currency}, {@code page} e {@code page_size} obrigatórios
     * ({@code page} começa em 1 e {@code page_size} aceita até 20000).
     *
     * @param currency            moeda dos preços (ex.: USD, BRL)
     * @param page                índice da página, começando em 1
     * @param pageSize            itens por página (1 a 20000)
     * @param excludePendingSale  excluir anúncios com venda pendente (opcional)
     * @param showOtherRegistrar  incluir anúncios de outros registradores (opcional)
     * @return página de anúncios numa promessa
     */
    public Future<ListingListResponse> getListings(@NonNull String currency, int page, int pageSize,
                                                   @Nullable Boolean excludePendingSale,
                                                   @Nullable Boolean showOtherRegistrar) {
        return getListings(currency, page, pageSize, excludePendingSale, showOtherRegistrar,
                null, null, null);
    }

    /**
     * Lista os anúncios públicos do marketplace da Dynadot com filtros de domínio.
     *
     * <p>O contrato v2 adicionou os filtros opcionais {@code tlds} (ex.: {@code "com"} ou
     * {@code "com,net"}), {@code min_length} e {@code max_length}.
     *
     * @param currency           moeda dos preços (ex.: USD, BRL)
     * @param page               índice da página, começando em 1
     * @param pageSize           itens por página (1 a 20000)
     * @param excludePendingSale excluir anúncios com venda pendente (opcional)
     * @param showOtherRegistrar incluir anúncios de outros registradores (opcional)
     * @param tlds               filtra por TLDs separados por vírgula (opcional)
     * @param minLength          tamanho mínimo do nome do domínio (opcional)
     * @param maxLength          tamanho máximo do nome do domínio (opcional)
     * @return página de anúncios numa promessa
     */
    public Future<ListingListResponse> getListings(@NonNull String currency, int page, int pageSize,
                                                   @Nullable Boolean excludePendingSale,
                                                   @Nullable Boolean showOtherRegistrar,
                                                   @Nullable String tlds,
                                                   @Nullable Integer minLength,
                                                   @Nullable Integer maxLength) {
        if (currency.isEmpty()) throw new IllegalArgumentException("currency is required.");
        if (page < 1) throw new IllegalArgumentException("page must start at 1.");
        if (pageSize < 1 || pageSize > 20000) {
            throw new IllegalArgumentException("page_size must be between 1 and 20000.");
        }
        if (minLength != null && maxLength != null && minLength > maxLength) {
            throw new IllegalArgumentException("min_length must not be greater than max_length.");
        }

        List<String> params = new ArrayList<>();
        params.add("currency=" + currency.toUpperCase());
        params.add("page=" + page);
        params.add("page_size=" + pageSize);
        if (excludePendingSale != null) params.add("exclude_pending_sale=" + excludePendingSale);
        if (showOtherRegistrar != null) params.add("show_other_registrar=" + showOtherRegistrar);
        if (tlds != null && !tlds.isBlank()) params.add("tlds=" + tlds);
        if (minLength != null) params.add("min_length=" + minLength);
        if (maxLength != null) params.add("max_length=" + maxLength);

        return requester.get(getPath("listings") + "?" + String.join("&", params))
                .thenApply(response -> response.asClazz(gson, ListingListResponse.class));
    }

    public Future<ListingListResponse> getListings(@NonNull String currency, int page, int pageSize) {
        return getListings(currency, page, pageSize, null, null);
    }

    /**
     * Define (ou remove) a venda de um domínio no aftermarket.
     *
     * <p>Contrato: {@code PUT /restful/v2/aftermarkets/domains/{domain_name}/for_sales}.
     * O contrato publica o segmento no plural ({@code aftermarkets}); os demais comandos
     * de aftermarket usam {@code aftermarket}. O caminho é mantido exatamente como
     * documentado pela Dynadot.
     *
     * @param action parâmetros do anúncio, incluindo {@code domain_camel_case}
     * @return conclusão da operação numa promessa
     */
    public CompletableFuture<Void> setForSale(@NonNull DomainForSale action) {
        if (action.getDomainName().isEmpty()) throw new InvalidDomainException(action.getDomainName());

        return requester.put("restful/v2/aftermarkets/domains/" + action.getDomainName() + "/for_sales",
                        action.toJSON().toString())
                .thenApply(response -> (Void) null);
    }

    /**
     * Remove um domínio de outro registrador da conta na Dynadot.
     *
     * <p>Contrato: {@code DELETE /restful/v2/aftermarket/other_registrar/domains/{domain_name}}.
     * Este comando exige o header {@code X-Signature}.
     *
     * @param domainName domínio cadastrado como de outro registrador
     * @return conclusão da remoção numa promessa
     */
    public CompletableFuture<Void> deleteOtherRegistrarDomain(@NonNull String domainName) {
        if (domainName.isEmpty()) throw new InvalidDomainException(domainName);

        CompletableFuture<Void> future = new CompletableFuture<>();
        requester.del(getPath("other_registrar/domains/" + domainName)).whenComplete((ignored, ex) -> {
            if (ex != null) {
                future.completeExceptionally(ex);
                return;
            }
            future.complete(null);
        });
        return future;
    }

    private String getPath(String additional) {
        return "restful/v2/aftermarket" + (additional != null ? "/" + additional : "");
    }
}
