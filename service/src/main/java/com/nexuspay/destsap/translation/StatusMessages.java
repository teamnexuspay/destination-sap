package com.nexuspay.destsap.translation;

import com.nexuspay.destsap.config.ParticipantProperties;
import com.nexuspay.destsap.iso20022.MessageIds;
import com.nexuspay.destsap.iso20022.NexusMessage;
import com.nexuspay.destsap.iso20022.NexusTime;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Builds this participant's pacs.002 answers (Nexus inbound format) from templates/pacs002.xml. */
@Component
public class StatusMessages {

    private static final String REASON = "\n      <StsRsnInf>\n        <Rsn>\n          <Cd>%s</Cd>\n        </Rsn>\n      </StsRsnInf>";
    private static final String SETTLED = "\n      <FctvIntrBkSttlmDt>\n        <Dt>%s</Dt>\n      </FctvIntrBkSttlmDt>";

    private final String bic;
    private final Clock clock;
    private final AtomicLong sequence = new AtomicLong();
    private final String template;

    public StatusMessages(ParticipantProperties properties, Clock clock) {
        this.bic = properties.bic();
        this.clock = clock;
        this.template = load();
    }

    /** The answer to a pacs.008: ACCC, or RJCT with a reason code. */
    public byte[] pacs002(PaymentFacts p, String status, String reason) {
        long seq = sequence.updateAndGet(n -> n >= 99_999_999L ? 1 : n + 1);
        String s = template
                .replace("${msgId}", MessageIds.build(clock, NexusMessage.PACS_002_INBOUND, MessageIds.Purpose.DEFAULT, seq, bic))
                .replace("${created}", NexusTime.format(clock.instant()))
                .replace("${orgnlMsgId}", XmlDoc.escape(nz(p.msgId())))
                .replace("${endToEndId}", XmlDoc.escape(nz(p.endToEndId())))
                .replace("${uetr}", XmlDoc.escape(nz(p.uetr())))
                .replace("${status}", status)
                .replace("${reason}", reason == null ? "" : REASON.formatted(XmlDoc.escape(reason)))
                .replace("${settled}", "ACCC".equals(status) ? SETTLED.formatted(LocalDate.now(clock.withZone(ZoneOffset.UTC))) : "")
                .replace("${instgAgt}", bic)
                .replace("${instdAgt}", XmlDoc.escape(nz(p.sourcePspBic())));
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String load() {
        try (InputStream in = StatusMessages.class.getResourceAsStream("/templates/pacs002.xml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("missing template pacs002.xml", e);
        }
    }
}
