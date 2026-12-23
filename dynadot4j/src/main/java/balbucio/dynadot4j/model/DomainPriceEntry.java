package balbucio.dynadot4j.model;

import balbucio.dynadot4j.utils.DynadotConvertUtils;
import com.google.gson.annotations.SerializedName;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;

@Getter
@ToString
@EqualsAndHashCode
public class DomainPriceEntry {

    private String currency;
    private String unit;
    @SerializedName("registration_price")
    private String registration;
    @SerializedName("renewal_price")
    private String renewal;
    @SerializedName("transfer_price")
    @Nullable
    private String transfer;
    @Nullable
    @SerializedName("restore_price")
    private String restore;

    public int getPeriod() {
        return DynadotConvertUtils.getYearPeriod(unit);
    }

    public double registrationPriceAsDouble() {
        return DynadotConvertUtils.priceAsDouble(currency, registration);
    }

    public BigDecimal registrationPriceAsDecimal() {
        return DynadotConvertUtils.priceAsDecimal(currency, registration);
    }

    public double renewalPriceAsDouble() {
        return DynadotConvertUtils.priceAsDouble(currency, orRegistration(renewal));
    }

    public BigDecimal renewalPriceAsDecimal() {
        return DynadotConvertUtils.priceAsDecimal(currency, orRegistration(renewal));
    }

    public double transferPriceAsDouble() {
        return DynadotConvertUtils.priceAsDouble(currency, orRegistration(transfer));
    }

    public BigDecimal transferPriceAsDecimal() {
        return DynadotConvertUtils.priceAsDecimal(currency, orRegistration(transfer));
    }

    public double restorePriceAsDouble() {
        return DynadotConvertUtils.priceAsDouble(currency, orRegistration(restore));
    }

    public BigDecimal restorePriceAsDecimal() {
        return DynadotConvertUtils.priceAsDecimal(currency, orRegistration(restore));
    }

    /**
     * O preço próprio do campo quando o registrador o informa; sem ele, cai no
     * preço de registro (comportamento histórico para respostas parciais).
     */
    private String orRegistration(@Nullable String value) {
        return value == null || value.isBlank() ? registration : value;
    }
}
