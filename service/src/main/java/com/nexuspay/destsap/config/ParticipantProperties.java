package com.nexuspay.destsap.config;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * This Destination SAP: its BIC, currency and the FX providers' accounts it holds (prototype seed, in memory).
 *
 * @param bic         this SAP's BIC (the pacs.008's InstgAgt must name it)
 * @param currency    the destination currency
 * @param fxpAccounts FX provider account id to opening balance
 */
@ConfigurationProperties("participant")
public record ParticipantProperties(String bic, String currency, Map<String, BigDecimal> fxpAccounts) {

    public ParticipantProperties {
        fxpAccounts = fxpAccounts == null ? Map.of() : Map.copyOf(fxpAccounts);
    }
}
