package balbucio.dynadot4j.model.webhook;

import com.google.gson.annotations.SerializedName;
import lombok.Getter;
import lombok.ToString;

/**
 * Dados do webhook {@code abuse_submitted}.
 *
 * <p>O evento traz o tipo de abuso denunciado ({@code abuse_type}) e o domínio
 * envolvido ({@code domain_name}).
 */
@Getter
@ToString
public class AbuseSubmittedData {

    @SerializedName("abuse_type")
    private String abuseType;
    @SerializedName("domain_name")
    private String domainName;
}
