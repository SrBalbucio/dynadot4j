package balbucio.dynadot4j.client;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.action.WatchlistQuery;
import balbucio.dynadot4j.model.WatchlistAddResult;
import balbucio.dynadot4j.model.WatchlistDomain;
import balbucio.dynadot4j.model.WatchlistListResponse;
import lombok.NonNull;
import org.jetbrains.annotations.Nullable;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.Future;

/**
 * Cliente da watchlist da Dynadot.
 *
 * <p>Endpoints cobertos (RESTful v2):
 * <ul>
 *     <li>{@code add_watchlist_domain} -> {@code POST /restful/v2/watchlist/domains}</li>
 *     <li>{@code list_watchlist_domain} -> {@code GET /restful/v2/watchlist/domains}</li>
 *     <li>{@code get_watchlist_domain} -> {@code GET /restful/v2/watchlist/domains/{watch_id}}</li>
 *     <li>{@code update_watchlist_domain} -> {@code PUT /restful/v2/watchlist/domains/{watch_id}}</li>
 *     <li>{@code remove_watchlist_domain} -> {@code DELETE /restful/v2/watchlist/domains/{watch_id}}</li>
 *     <li>{@code set_active_watchlist_domain} -> {@code PUT /restful/v2/watchlist/domains/{watch_id}/active}</li>
 *     <li>{@code set_inactive_watchlist_domain} -> {@code PUT /restful/v2/watchlist/domains/{watch_id}/inactive}</li>
 * </ul>
 */
public class WatchlistClient extends Client {

    public WatchlistClient(Dynadot dynadot) {
        super(dynadot);
    }

    /**
     * Adiciona domínios à watchlist.
     *
     * <p>Contrato: {@code POST /restful/v2/watchlist/domains} com
     * {@code domain_name_list} obrigatório (no máximo 10 domínios por requisição).
     *
     * @param domainNames domínios a adicionar
     * @return ids criados e domínios que já estavam na watchlist
     */
    public Future<WatchlistAddResult> addDomains(@NonNull List<String> domainNames) {
        if (domainNames.isEmpty()) {
            throw new IllegalArgumentException("domain_name_list is required.");
        }
        if (domainNames.size() > 10) {
            throw new IllegalArgumentException("domain_name_list accepts at most 10 domains.");
        }
        JSONObject body = new JSONObject().put("domain_name_list", new JSONArray(domainNames));
        return requester.post(getPath("domains"), body.toString())
                .thenApply(response -> response.asClazz(gson, WatchlistAddResult.class));
    }

    /**
     * Lista os domínios da watchlist sem filtros.
     *
     * @return página da watchlist numa promessa
     */
    public Future<WatchlistListResponse> listDomains() {
        return listDomains(null);
    }

    /**
     * Lista os domínios da watchlist com filtros opcionais.
     *
     * <p>Contrato: {@code GET /restful/v2/watchlist/domains}. A resposta traz
     * {@code watch_domain_list} e {@code total}.
     *
     * @param query filtros opcionais; pode ser nulo
     * @return página da watchlist numa promessa
     */
    public Future<WatchlistListResponse> listDomains(@Nullable WatchlistQuery query) {
        List<String> params = query != null ? query.toQueryParams() : List.of();
        String path = getPath("domains") + (params.isEmpty() ? "" : "?" + String.join("&", params));
        return requester.get(path)
                .thenApply(response -> response.asClazz(gson, WatchlistListResponse.class));
    }

    /**
     * Recupera um domínio específico da watchlist.
     *
     * <p>Contrato: {@code GET /restful/v2/watchlist/domains/{watch_id}}.
     *
     * @param watchId id do domínio na watchlist
     * @return domínio da watchlist numa promessa
     */
    public Future<WatchlistDomain> getDomain(long watchId) {
        return requester.get(getPath("domains/" + watchId))
                .thenApply(response -> {
                    JSONObject data = response.asJSON();
                    if (!data.has("watch_domain") || data.isNull("watch_domain")) return null;
                    return gson.fromJson(data.getJSONObject("watch_domain").toString(), WatchlistDomain.class);
                });
    }

    /**
     * Atualiza o registro de um domínio na watchlist.
     *
     * <p>Contrato: {@code PUT /restful/v2/watchlist/domains/{watch_id}} sem parâmetros.
     *
     * @param watchId id do domínio na watchlist
     * @return promessa de conclusão
     */
    public Future<Void> updateDomain(long watchId) {
        return requester.put(getPath("domains/" + watchId), "{}")
                .thenApply(response -> null);
    }

    /**
     * Remove um domínio da watchlist.
     *
     * <p>Contrato: {@code DELETE /restful/v2/watchlist/domains/{watch_id}} com
     * {@code confirm_delete_backorder} obrigatório no corpo.
     *
     * @param watchId                 id do domínio na watchlist
     * @param confirmDeleteBackorder  se backorders associados também devem ser removidos
     * @return promessa de conclusão
     */
    public Future<Void> removeDomain(long watchId, boolean confirmDeleteBackorder) {
        JSONObject body = new JSONObject()
                .put("confirm_delete_backorder", confirmDeleteBackorder);
        return requester.del(getPath("domains/" + watchId), body.toString())
                .thenApply(response -> null);
    }

    /**
     * Remove um domínio da watchlist sem confirmar a remoção de backorders associados.
     */
    public Future<Void> removeDomain(long watchId) {
        return removeDomain(watchId, false);
    }

    /**
     * Ativa um domínio da watchlist.
     *
     * <p>Contrato: {@code PUT /restful/v2/watchlist/domains/{watch_id}/active}.
     *
     * @param watchId id do domínio na watchlist
     * @return promessa de conclusão
     */
    public Future<Void> setActive(long watchId) {
        return requester.put(getPath("domains/" + watchId + "/active"), "{}")
                .thenApply(response -> null);
    }

    /**
     * Desativa um domínio da watchlist.
     *
     * <p>Contrato: {@code PUT /restful/v2/watchlist/domains/{watch_id}/inactive} com
     * {@code confirm_delete_backorder} obrigatório no corpo.
     *
     * @param watchId                 id do domínio na watchlist
     * @param confirmDeleteBackorder  se backorders associados também devem ser removidos
     * @return promessa de conclusão
     */
    public Future<Void> setInactive(long watchId, boolean confirmDeleteBackorder) {
        JSONObject body = new JSONObject()
                .put("confirm_delete_backorder", confirmDeleteBackorder);
        return requester.put(getPath("domains/" + watchId + "/inactive"), body.toString())
                .thenApply(response -> null);
    }

    /**
     * Desativa um domínio da watchlist sem confirmar a remoção de backorders associados.
     */
    public Future<Void> setInactive(long watchId) {
        return setInactive(watchId, false);
    }

    private String getPath(String additional) {
        return "restful/v2/watchlist" + (additional != null ? "/" + additional : "");
    }
}
