package com.nexuspay.destsap.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nexuspay.destsap.iso20022.Direction;
import com.nexuspay.destsap.iso20022.XsdValidator;
import com.nexuspay.destsap.support.TestBase;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SapFlowTest extends TestBase {

    private static final XsdValidator XSD = XsdValidator.load();

    private static void assertStatus(HttpResponse<String> r, String status, String reason) {
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(XSD.validate(r.body().getBytes(StandardCharsets.UTF_8), Direction.INBOUND).valid(), r.body());
        assertTrue(r.body().contains("<TxSts>" + status + "</TxSts>"), r.body());
        if (reason != null) {
            assertTrue(r.body().contains("<Cd>" + reason + "</Cd>"), r.body());
        }
    }

    private String available(String account, boolean demo) throws Exception {
        HttpResponse<String> r = demo ? get("/v1/fxp-accounts/" + account, "X-Demo-Mode", "true") : get("/v1/fxp-accounts/" + account);
        assertEquals(200, r.statusCode());
        return r.body().replaceAll(".*\"available\":([0-9.]+).*", "$1");
    }

    @Test
    void fundsAreReservedThenPaidOut() throws Exception {
        int seq = nextSeq();
        UUID uetr = UUID.randomUUID();
        assertStatus(post("/iso20022/pacs008", pacs008(seq, uetr, "FXPSGD0001", "FXPSGD0002")), "ACCC", null);
        assertEquals("999864.33", available("FXPSGD0002", false));
        assertEquals(202, post("/iso20022/pacs002", pacs002(seq, uetr, "ACCC")).statusCode());
        assertEquals("999864.33", available("FXPSGD0002", false));
    }

    @Test
    void rejectionReleasesTheReservation() throws Exception {
        int seq = nextSeq();
        UUID uetr = UUID.randomUUID();
        assertStatus(post("/iso20022/pacs008", pacs008(seq, uetr, "FXPSGD0001", "FXPSGD0003")), "ACCC", null);
        assertEquals(202, post("/iso20022/pacs002", pacs002(seq, uetr, "RJCT")).statusCode());
        assertEquals("1000000.00", available("FXPSGD0003", false));
    }

    @Test
    void insufficientFundsAreRefused() throws Exception {
        assertStatus(post("/iso20022/pacs008", pacs008(nextSeq(), UUID.randomUUID(), "FXPSGD0001", "FXPSGD0009")), "RJCT", "AM04");
    }

    @Test
    void unknownAccountIsRefused() throws Exception {
        assertStatus(post("/iso20022/pacs008", pacs008(nextSeq(), UUID.randomUUID(), "FXPSGD0001", "FXPSGD0404")), "RJCT", "AC03");
    }

    @Test
    void demoTrafficUsesItsOwnBook() throws Exception {
        assertStatus(post("/iso20022/pacs008", pacs008(nextSeq(), UUID.randomUUID()), "X-Demo-Mode", "true"), "ACCC", null);
        assertEquals("999864.33", available("FXPSGD0001", true));
        assertEquals("1000000.00", available("FXPSGD0001", false));
    }

    @Test
    void testModeAcceptsWithoutTouchingAccounts() throws Exception {
        assertStatus(post("/iso20022/pacs008", pacs008(nextSeq(), UUID.randomUUID(), "FXPSGD0001", "FXPSGD0009"), "X-Test-Mode", "true"), "ACCC", null);
        assertEquals("10.00", available("FXPSGD0009", false));
    }
}
