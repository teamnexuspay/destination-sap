package com.nexuspay.destsap.api;

import com.nexuspay.destsap.accounts.FxpAccounts;
import com.nexuspay.destsap.config.ParticipantProperties;
import com.nexuspay.destsap.iso20022.Direction;
import com.nexuspay.destsap.iso20022.ValidationResult;
import com.nexuspay.destsap.iso20022.XsdValidator;
import com.nexuspay.destsap.translation.PaymentFacts;
import com.nexuspay.destsap.translation.StatusMessages;
import com.nexuspay.destsap.translation.XmlDoc;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the Destination IPS operator calls (its DESTINATION_SAP_URL):
 * <ul>
 *   <li>{@code POST /iso20022/pacs008}: check the FX provider's funds and reserve them; answers a pacs.002 at once,
 *       ACCC or RJCT (AGNT not this SAP, AC03 no such FX provider account, AM04 insufficient funds);</li>
 *   <li>{@code POST /iso20022/pacs002}: the final status; ACCC pays the reservation out, anything else releases it.</li>
 * </ul>
 * X-Test-Mode answers ACCC without touching any account; X-Demo-Mode uses the separate demo book.
 */
@RestController
public class SapController {

    private static final Logger log = LoggerFactory.getLogger(SapController.class);
    private static final MediaType XML = MediaType.APPLICATION_XML;

    private final XsdValidator validator;
    private final StatusMessages messages;
    private final FxpAccounts accounts;
    private final ParticipantProperties properties;

    public SapController(XsdValidator validator, StatusMessages messages, FxpAccounts accounts, ParticipantProperties properties) {
        this.validator = validator;
        this.messages = messages;
        this.accounts = accounts;
        this.properties = properties;
    }

    @PostMapping(path = "/iso20022/pacs008", consumes = {"application/xml", "text/xml"}, produces = "application/xml")
    public ResponseEntity<byte[]> pacs008(@RequestBody byte[] xml,
                                          @RequestHeader(name = "X-Test-Mode", required = false) String testMode,
                                          @RequestHeader(name = "X-Demo-Mode", required = false) String demoMode) {
        ValidationResult v = validator.validate(xml, Direction.OUTBOUND);
        if (!v.valid()) {
            return ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN).body(v.errors().toString().getBytes());
        }
        PaymentFacts f = PaymentFacts.read(xml);
        String reason = null;
        if (!Modes.on(testMode)) {
            if (!properties.bic().equals(f.sapBic())) {
                reason = "AGNT";
            } else {
                reason = switch (accounts.book(Modes.on(demoMode)).reserve(f.uetr(), f.fxpAccount(), f.amount())) {
                    case RESERVED, ALREADY_RESERVED -> null;
                    case NO_SUCH_ACCOUNT -> "AC03";
                    case INSUFFICIENT_FUNDS -> "AM04";
                };
            }
        }
        log.info("Funds check {} for {} {} on {}: {}", f.uetr(), f.amount(), f.currency(), f.fxpAccount(), reason == null ? "ACCC" : reason);
        return ResponseEntity.ok().contentType(XML).body(messages.pacs002(f, reason == null ? "ACCC" : "RJCT", reason));
    }

    @PostMapping(path = "/iso20022/pacs002", consumes = {"application/xml", "text/xml"})
    public ResponseEntity<Void> pacs002(@RequestBody byte[] xml,
                                        @RequestHeader(name = "X-Test-Mode", required = false) String testMode,
                                        @RequestHeader(name = "X-Demo-Mode", required = false) String demoMode) {
        ValidationResult v = validator.validate(xml, Direction.INBOUND);
        if (!v.valid()) {
            return ResponseEntity.badRequest().build();
        }
        XmlDoc d = XmlDoc.parse(xml);
        String uetr = d.text("TxInfAndSts", "OrgnlUETR");
        String status = d.text("TxInfAndSts", "TxSts");
        if (!Modes.on(testMode) && uetr != null) {
            FxpAccounts.Book book = accounts.book(Modes.on(demoMode));
            boolean done = "ACCC".equals(status) ? book.settle(uetr) : book.release(uetr);
            log.info("Final status {} for {}: {}", status, uetr, done ? "applied" : "no reservation");
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @GetMapping("/v1/fxp-accounts")
    public Map<String, BigDecimal> list(@RequestHeader(name = "X-Demo-Mode", required = false) String demoMode) {
        return accounts.book(Modes.on(demoMode)).balances();
    }

    @GetMapping("/v1/fxp-accounts/{account}")
    public ResponseEntity<Map<String, Object>> account(@PathVariable String account,
                                                       @RequestHeader(name = "X-Demo-Mode", required = false) String demoMode) {
        FxpAccounts.Book book = accounts.book(Modes.on(demoMode));
        BigDecimal balance = book.balance(account);
        if (balance == null) {
            return ResponseEntity.notFound().build();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("account", account);
        body.put("currency", properties.currency());
        body.put("available", balance);
        body.put("reserved", book.reserved(account));
        body.put("statement", book.statement(account));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/v1/connectivity/heartbeat")
    public Map<String, String> heartbeat() {
        return Map.of("status", "UP", "participant", properties.bic());
    }
}
