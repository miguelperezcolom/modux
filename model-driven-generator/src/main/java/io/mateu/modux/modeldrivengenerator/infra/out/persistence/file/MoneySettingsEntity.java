package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * How the system handles money (X-07): the project's {@code money}. With it, every {@code money}
 * field of an aggregate is rounded to the scale of its currency on every change, and a currency left
 * empty takes the caller's default one.
 *
 * @param defaultCurrency the ISO 4217 code used when a row names none ({@code EUR}); each scope may
 *     override it at runtime ({@code modux.money.default-currency.<scope>})
 * @param rounding the rounding mode of every currency without one of its own ({@code HALF_UP} when
 *     not given; any {@link java.math.RoundingMode} name)
 * @param currencies currencies whose scale or rounding differ from the ISO default (a currency not
 *     listed rounds to its ISO fraction digits)
 */
@lombok.Builder(toBuilder = true)
public record MoneySettingsEntity(String defaultCurrency, String rounding, List<CurrencyEntity> currencies) {

    public MoneySettingsEntity {
        if (currencies == null) currencies = List.of();
    }

    /**
     * A currency's own rules.
     *
     * @param code its ISO 4217 code ({@code JPY}); a code java.util.Currency does not know is accepted
     *     here (a points currency, a crypto), with the scale given
     * @param scale the decimals amounts in it keep (JPY 0, EUR 2, a fuel price 3)
     * @param rounding its rounding mode (else the project's)
     */
    public record CurrencyEntity(String code, Integer scale, String rounding) {
    }
}
