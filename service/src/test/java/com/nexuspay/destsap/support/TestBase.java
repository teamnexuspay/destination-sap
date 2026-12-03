package com.nexuspay.destsap.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

/** The service over real HTTP; samples are the worked example from contracts/samples with fresh IDs per test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class TestBase {

    private static final AtomicInteger SEQ = new AtomicInteger(100);

    @Autowired
    protected Environment env;

    protected final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    protected static int nextSeq() {
        return SEQ.incrementAndGet();
    }

    public static String sample(String name, int seq, UUID uetr) {
        try {
            return Files.readString(Path.of("../contracts/samples", name))
                    .replace("00000001", String.format("%08d", seq))
                    .replace("XXX00001", "XXX" + String.format("%05d", seq))
                    .replace("3f2b1c9e-7a4d-4e8b-9c1a-5d6e7f8a9b0c", uetr.toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The worked-example payment (SGD 135.67, FX provider account FXPSGD0001) with optional edits. */
    protected static String pacs008(int seq, UUID uetr, String... edits) {
        String s = sample("pacs.008.001.13_outbound.xml", seq, uetr);
        for (int i = 0; i + 1 < edits.length; i += 2) {
            s = s.replace(edits[i], edits[i + 1]);
        }
        return s;
    }

    /** A final status from the Destination IPS for this payment. */
    protected static String pacs002(int seq, UUID uetr, String status) {
        return sample("pacs.002.001.15_inbound.xml", seq, uetr).replaceAll("<TxSts>[A-Z]{4}</TxSts>", "<TxSts>" + status + "</TxSts>");
    }

    protected HttpResponse<String> post(String path, String xml, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/xml").POST(HttpRequest.BodyPublishers.ofString(xml));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> get(String path, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + path)).GET();
        for (int i = 0; i + 1 < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected String base() {
        return "http://127.0.0.1:" + env.getProperty("local.server.port");
    }
}
