package balbucio.dynadot4j.action;

import lombok.Getter;
import lombok.ToString;
import org.json.JSONObject;

import java.util.Objects;

/**
 * Requisição do comando {@code set_for_sale} (aftermarket da Dynadot).
 *
 * <p>Contrato: {@code PUT /restful/v2/aftermarkets/domains/{domain_name}/for_sales}.
 * Os campos obrigatórios pelo contrato são {@code for_sale_type}, {@code listing_type}
 * e {@code description}; os demais são opcionais e só são enviados quando preenchidos.
 *
 * <p>Valores suportados:
 * <ul>
 *   <li>{@code for_sale_type}: {@code not_for_sale}, {@code marketplace}, {@code auction},
 *       {@code portfolio_auction}, {@code broker_service}</li>
 *   <li>{@code listing_type}: {@code buy_now}, {@code make_offer}, {@code buy_now_and_make_offer}</li>
 * </ul>
 *
 * <p>{@code domain_camel_case} define a capitalização exibida do domínio (por exemplo,
 * {@code Example.com}). Precisa corresponder a {@code domain_name} ignorando maiúsculas e
 * minúsculas; quando omitido, a API usa o próprio {@code domain_name}.
 */
@Getter
@ToString
public class DomainForSale {

    private final String domainName;
    private String domainCamelCase;
    private String forSaleType;
    private String listingType;
    private String description;
    private String currency;
    private String price;
    private String minimumOfferPrice;
    private String installment;
    private Integer maximumInstallments;
    private String category;
    private String subCategory;
    private Boolean allowSeoIndex;

    public DomainForSale(String domainName) {
        this.domainName = Objects.requireNonNull(domainName, "domainName");
    }

    public static DomainForSale create(String domainName) {
        return new DomainForSale(domainName);
    }

    public DomainForSale withDomainCamelCase(String domainCamelCase) {
        this.domainCamelCase = domainCamelCase;
        return this;
    }

    public DomainForSale withForSaleType(String forSaleType) {
        this.forSaleType = forSaleType;
        return this;
    }

    public DomainForSale withListingType(String listingType) {
        this.listingType = listingType;
        return this;
    }

    public DomainForSale withDescription(String description) {
        this.description = description;
        return this;
    }

    public DomainForSale withCurrency(String currency) {
        this.currency = currency;
        return this;
    }

    public DomainForSale withPrice(String price) {
        this.price = price;
        return this;
    }

    public DomainForSale withMinimumOfferPrice(String minimumOfferPrice) {
        this.minimumOfferPrice = minimumOfferPrice;
        return this;
    }

    public DomainForSale withInstallment(String installment) {
        this.installment = installment;
        return this;
    }

    public DomainForSale withMaximumInstallments(Integer maximumInstallments) {
        this.maximumInstallments = maximumInstallments;
        return this;
    }

    public DomainForSale withCategory(String category) {
        this.category = category;
        return this;
    }

    public DomainForSale withSubCategory(String subCategory) {
        this.subCategory = subCategory;
        return this;
    }

    public DomainForSale withAllowSeoIndex(Boolean allowSeoIndex) {
        this.allowSeoIndex = allowSeoIndex;
        return this;
    }

    /**
     * Monta o corpo JSON do comando, omitindo os campos opcionais não preenchidos.
     */
    public JSONObject toJSON() {
        JSONObject body = new JSONObject();
        if (domainCamelCase != null && !domainCamelCase.isEmpty()) body.put("domain_camel_case", domainCamelCase);
        if (forSaleType != null) body.put("for_sale_type", forSaleType);
        if (listingType != null) body.put("listing_type", listingType);
        if (description != null) body.put("description", description);
        if (currency != null && !currency.isEmpty()) body.put("currency", currency);
        if (price != null && !price.isEmpty()) body.put("price", price);
        if (minimumOfferPrice != null && !minimumOfferPrice.isEmpty()) {
            body.put("minimum_offer_price", minimumOfferPrice);
        }
        if (installment != null && !installment.isEmpty()) body.put("installment", installment);
        if (maximumInstallments != null) body.put("maximum_installments", maximumInstallments);
        if (category != null && !category.isEmpty()) body.put("category", category);
        if (subCategory != null && !subCategory.isEmpty()) body.put("sub_category", subCategory);
        if (allowSeoIndex != null) body.put("allow_seo_index", allowSeoIndex);
        return body;
    }
}
