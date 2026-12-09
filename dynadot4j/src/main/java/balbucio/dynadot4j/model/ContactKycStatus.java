package balbucio.dynadot4j.model;

import com.google.gson.annotations.SerializedName;
import lombok.Getter;
import lombok.ToString;

/**
 * Estado de verificação KYC de um contato.
 *
 * <p>Retornado por {@code get_contact_kyc_info}
 * ({@code GET /restful/v2/contacts/{contact_id}/get_kyc_info}) e por
 * {@code create_contact_kyc_request}
 * ({@code POST /restful/v2/contacts/{contact_id}/create_kyc_request}).
 *
 * <p>Valores observados de {@code kyc_status}: {@code not_started},
 * {@code action_required}, {@code approved}, {@code rejected},
 * {@code in_review} e {@code expired}.
 */
@Getter
@ToString
public class ContactKycStatus {

    @SerializedName("kyc_status")
    private String kycStatus;

    /**
     * URL para o cliente concluir a verificação.
     * A API não retorna o campo para contas reseller.
     */
    @SerializedName("kyc_verification_url")
    private String kycVerificationUrl;
}
