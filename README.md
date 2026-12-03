# destination-sap

The **Destination Settlement Access Provider (SAP)**: the bank in the destination country that holds the FX providers' destination-currency accounts and pays out on their behalf (Nexus payment steps 7, 8 and 11).

Part of **NexusPay**, the DRUNIX Hackathon 2026 prototype by Team BNS Workflow — one hub linking domestic instant
payment systems, based on the BIS Innovation Hub's Project Nexus blueprint. Organisation: https://github.com/teamnexuspay

## Where it sits

```
Destination IPS operator ──POST /iso20022/pacs008──▶ destination-sap   (synchronous: pacs.002 ACCC or RJCT)
Destination IPS operator ──POST /iso20022/pacs002──▶ destination-sap   (final status)
```

`destination-ips-operator` calls this service when its `DESTINATION_SAP_URL` points here, for example
`http://destination-sap-backend.destination-sap:8086`. Left empty, the operator simulates this participant itself.

## Behaviour

- **pacs.008:** the FX provider account is the pacs.008's `IntrmyAgt2Acct`, the amount its `IntrBkSttlmAmt`.
  The SAP reserves the amount and answers **ACCC**, or **RJCT** with `AGNT` (another SAP named as `InstgAgt`),
  `AC03` (no such FX provider account) or `AM04` (insufficient funds). Repeating a payment changes nothing.
- **pacs.002:** ACCC pays the reservation out; any other status releases it back to the FX provider.
- Prototype accounts (SGD): `FXPSGD0001`–`FXPSGD0003` with 1,000,000.00, `FXPSGD0009` with 10.00 (to show AM04).

Modes, as in every NexusPay service: `X-Test-Mode: true` (mock) answers ACCC without changing any account;
`X-Demo-Mode: true` uses a separate demo book; no header is live. Data is in memory in every profile.

## API

The contract is `service/src/main/resources/static/openapi.yaml` (Swagger at `/swagger-ui.html`). Every XML example in
it is validated against the Nexus XSDs in `contracts/xsd` by `OpenApiContractTest`.

| Endpoint | Purpose |
|---|---|
| `POST /iso20022/pacs008` | Check and accept a payment; answers a pacs.002 at once |
| `POST /iso20022/pacs002` | Final status from the Destination IPS operator |
| `GET /v1/fxp-accounts` | All FX provider balances |
| `GET /v1/fxp-accounts/{account}` | One account: available, reserved, statement |
| `GET /v1/connectivity/heartbeat` | Liveness |

## Run

```bash
./gradlew build                 # compile, tests, contract checks
./gradlew :service:bootRun      # http://localhost:8086
curl -X POST -H 'Content-Type: application/xml' --data-binary @contracts/samples/pacs.008.001.13_outbound.xml \
  localhost:8086/iso20022/pacs008
```

Container: `docker build -t destination-sap .` · Kubernetes: `k8s/destination-sap/` (one replica; in-memory data) · AWS CodeBuild: `buildspec.yml`.

## Stack

Java 25, Spring Boot 4, Gradle, Jackson 3, springdoc; JAXB classes generated from the Nexus XSDs. CI: build and tests,
CodeQL, dependency review, OWASP ZAP baseline; Dependabot.

Contact: [teamnexuspay@gmail.com](mailto:teamnexuspay@gmail.com) · Licence: Apache 2.0.
