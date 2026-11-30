# Destination SAP (Settlement Access Provider)

**Destination Settlement Access Provider** (2021 blueprint: Destination Liquidity Provider). **Indirect participant (an IPS member).** Checks the FXP has enough SGD and approves the payout (step 8). Faces liquidity risk because it doesn't set the FXP's rates, and manages it by agreement with the FXP.

> Holds the FXP's destination-currency account inside the destination IPS and pays the Destination PSP from it for every Nexus payment.

Part of the **NexusPay** proof of concept: a multilateral instant cross-border payment scheme that implements the BIS Innovation Hub **Project Nexus** specification on **Hyperledger Fabric**. Each participant in a Nexus payment is a separate repository.

**Status:** specification, ready for implementation · **Owner:** NexusPay Technical Operator · **Contact:** teamnexuspay@gmail.com

---

## 1. Where this repo fits

| Repo | Participant |
|---|---|
| [`nexuspay-gateway`](https://github.com/teamnexuspay/nexuspay-gateway) | NexusPay hub: Drunix ledger platform (a Hyperledger Fabric fork), the `nexuspay` chaincode, the Source and Destination Gateways and the network configuration ([`nexuspay-network/`](https://github.com/teamnexuspay/nexuspay-gateway/tree/main/nexuspay-network)) |
| [`source-psp`](https://github.com/teamnexuspay/source-psp) | Source PSP |
| [`source-ips-operator`](https://github.com/teamnexuspay/source-ips-operator) | Source IPS Operator |
| [`fxp`](https://github.com/teamnexuspay/fxp) | FX Provider (FXP) |
| [`source-sap`](https://github.com/teamnexuspay/source-sap) | Source SAP |
| [`destination-ips-operator`](https://github.com/teamnexuspay/destination-ips-operator) | Destination IPS Operator |
| [`destination-sap`](https://github.com/teamnexuspay/destination-sap) | Destination SAP **← this repo** |
| [`destination-psp`](https://github.com/teamnexuspay/destination-psp) | Destination PSP |

**The 13-step payment** (2024 worked example in the spec: EUR → SGD, €100 debited, rate 1.3774, S$135 credited). NexusPay holds no funds: it coordinates two domestic instant payments (steps 3 and 11), and the chaincode confirms within 60 seconds or reverses.

```mermaid
sequenceDiagram
    participant SP as Source PSP
    participant SI as Source IPS
    participant SS as Source SAP (FXP's EUR a/c)
    participant N as NexusPay gateways (Fabric)
    participant FX as FXP
    participant DI as Destination IPS
    participant DS as Destination SAP (FXP's SGD a/c)
    participant DP as Destination PSP
    Note over SP,DP: Before step 1: reference data, quotes, acmt.023/acmt.024 proxy resolution, Sender confirms
    SP->>SP: 1. Debit Sender €100 (keeps €1.50 fee)
    SP->>SI: 2. pacs.008
    SI->>SS: 3. Settle €98.50: Source PSP → FXP's EUR account
    SI->>N: 4. Forward pacs.008 to the Source Gateway
    N->>N: 5. Look up quote, apply 1.3774 → S$135.67, transform agents
    N->>DI: 6. Forward pacs.008 to the Destination IPS
    DI->>DS: 7. Send to the Destination SAP for review
    DS-->>DI: 8. FXP has the funds: approve payout
    DI->>DP: 9. pacs.008 for acceptance
    DP-->>DI: 10. Accept
    DI->>DP: 11. Settle S$135.67: FXP's SGD account → Destination PSP
    DP->>DP: 12. Deduct S$0.67 fee, credit Recipient S$135
    DP-->>SP: 13. pacs.002 back via Destination IPS → NexusPay → Source IPS, Sender told
    N-->>FX: Payment notification (callback)
```

## 2. Role

In the **destination** country, the SAP holds the FXP's SGD account. When the Destination IPS sends a payment for review (step 7), the SAP **checks the FXP has enough funds and approves the payout (step 8)**; the IPS then debits the FXP account and credits the Destination PSP (step 11), using one of the methods in spec 11.5.2. The SAP does not set the FXP's rates, so it carries **liquidity risk** and manages it by agreement with the FXP (prefunding, limits, top-ups). The 2021 blueprint called this role the Destination Liquidity Provider.

**How it connects:** to the **Destination IPS** as a domestic participant (`destination-ips-operator`) and to the FXP (`fxp`) for balances and top-ups. It does not connect to NexusPay directly.

## 3. Responsibilities

1. Onboard the FXP and open its destination-currency account.
2. **Step 8:** on the review request (step 7), check the FXP's balance and limits and approve the payout, or reject immediately if not covered (no partial payments).
3. Support the agreed method so the Destination IPS can debit the FXP account and credit the Destination PSP instantly (step 11).
4. Agree liquidity terms with the FXP (prefunding, limits, top-up times), since the SAP does not control the FXP's rates or volumes.
5. Provide real-time balances and low-balance alerts to the FXP; accept top-ups.
6. Reverse on RJCT if the Destination PSP rejects after settlement.

## 4. Interfaces

| Direction | Interface | Purpose |
|---|---|---|
| From Destination IPS | Review request (step 7) | Can the FXP fund this payout? |
| To Destination IPS | Approve / reject (step 8) | Within the time budget |
| From Destination IPS | Settlement debit (step 11) | FXP account → Destination PSP |
| To FXP | Balance, statement, alert API | Liquidity management |
| From FXP | Top-up confirmation | Funding |

## 5. Data contract

Source of truth: **Nexus Message Specifications** (`2026-10-29-Nexus-Message-Specifications-final.xlsx`, Nexus Message Guidelines, all messages in draft), extracted to [`contracts/`](contracts/): `CONTRACTS.md` (required fields and reject rules per message) and one CSV per message and direction. The guidelines govern **IPSO ↔ Nexus** messages; for this PoC every IPSO also applies them to its own PSPs and SAPs, so all repos share one data model. Status legend (CPMI): **M** mandatory · **RC** recommended · **C** conditional · **O** optional · **N** must not be present (rejected).

| Message / field | Meaning for the Destination SAP |
|---|---|
| `pacs.008` (Nexus to IPSO) `InstgAgt` | **Destination SAP** is the Instructing Agent on the destination leg |
| `pacs.008` `IntrmyAgt2` / `IntrmyAgt2Acct` | Identifies the Destination SAP and the **FXP's SGD account**; debited at step 11 for the destination amount (S$135.67) |
| `pacs.002` (IPSO to Nexus) | `TxSts` is set by the Destination PSP **or the Destination SAP**: the SAP can reject the payout at step 8 with `RJCT` + reason (e.g. `AM04` insufficient funds), and is then the `InstgAgt` of the `pacs.002` |
| `camt.054` | Daily report the Destination IPS reconciles against FXP account debits |

**Schemas to read:** the destination-leg [`pacs.008` outbound XSD](contracts/xsd/pacs.008.001.13_Nexus_outbound.xsd) ([sample](contracts/samples/pacs.008.001.13_outbound.xml): `InstgAgt` and `IntrmyAgt2` = Destination SAP, `IntrmyAgt2Acct` = FXP's SGD account, `PrvsInstgAgt1` = Source SAP) and the [`pacs.002` inbound XSD](contracts/xsd/pacs.002.001.15_Nexus_inbound.xsd) for a rejection at step 8.

**Rules from the XSDs that matter here:**

- The amount you approve at step 8 is the Leg 2 `IntrBkSttlmAmt` in SGD, already rounded by Nexus (ROUND_HALF_UP).
- If you reject, the Destination IPS sends `pacs.002 RJCT` with your reason and you as `InstgAgt`; no settlement happens at step 11.

## 6. Flows to implement

1. **Review and payout:** review request (7) → balance check → approve (8) → IPS settles FXP account → Destination PSP (11).
2. **Insufficient funds:** reject to IPS → payment rejected end to end.
3. **FXP servicing:** alerts, statements, top-ups.

## 7. Data it owns

- FXP accounts, balances, limits.
- Ledger entries keyed by UETR.

## 8. Errors, exceptions and timeouts

- Balance below payment amount → reject at step 8 with `pacs.002 RJCT` (e.g. `AM04` insufficient funds); the SAP is then the `InstgAgt` of the `pacs.002`.
- IPS reversal after debit → re-credit FXP account.

## 9. On NexusPay (Hyperledger Fabric)

- Not a Fabric organisation in the PoC; its account appears in `pacs.008` as Intermediary Agent / Intermediary Agent Account for the destination leg.
- Balance visibility for the FXP is essential because liquidity failures here reject payments.

## Shared rules (apply to every repo)

| Rule | Requirement |
|---|---|
| Message standard | ISO 20022 2025 release: `pacs.008.001.13`, `pacs.002.001.15`, `acmt.023.001.04`, `acmt.024.001.04`, `pacs.028.001.06`, `camt.054.001.13`, `camt.056.001.11`, `camt.029.001.13`, `admi.002.001.01`, `admi.004.001.02` (`pacs.004.001.14` defined for future use only). Validate against the Nexus inbound/outbound XSDs. |
| Message ID | 35 characters: `YYYYMMDD` + `N` + `X` + type (`PS08`, `PS02`, `PS28`, `AC23`, `AC24`, `CA54`, `CA56`, `CA29`) + purpose digit (`1` default / proxy, `2` account verification) + 8-char sender sequence + 11-char sender ID (BIC-11 or Nexus-assigned) + `X`; date today or yesterday (UTC); unique per sender. |
| Payment ID | Every payment carries a **UETR** (UUID v4, RFC 4122), unchanged end to end and repeated in every `pacs.002` and any return. |
| Time | **UTC** in all messages, logs and APIs, millisecond precision `YYYY-MM-DDThh:mm:ss.sssZ`; numeric offsets are rejected. |
| Codes | ISO 20022 External Code Set only, in `<Cd>` (status, reason, proxy type, purpose). `<Prtry>` is rejected. |
| One payment per message | `NbOfTxs` = 1; `ChrgBr` = `DEBT`; two `ChrgsInf` lines (Source PSP fee, Destination PSP fee). |
| Character set | Restricted Latin set (CPMI). Identifiers must not start/end with `/` or contain `//`. |
| Timing | The NexusPay chaincode enforces a **60-second** end-to-end window for a payment. Every hop must respond well inside it. |
| Fees | Fully transparent: debit amount, effective FX rate, Destination PSP deducted fee (computed in advance) and credit amount are known before the Sender confirms. |
| Security (direct connections) | mTLS with OAuth2 client credentials bound to the certificate, per-API scopes, RFC 9421 message signatures (`rsa-pss-sha512`), `Content-Digest: sha-512`. On NexusPay the client certificate maps to a Fabric MSP identity. |
| Async semantics | `202 Accepted` means "received for processing", never "payment succeeded". The business answer arrives later as its own message. An XSD failure is refused with **HTTP 400**. |
| Personal data | Keep it out of logs and reports; operations APIs never return personal data. |

## 10. Technology stack and repository layout

Java 25 service; an indirect participant reached through the Destination IPS. The stack is the same in every NexusPay participant repo, so code and people can move between them.

| Area | Choice |
|---|---|
| Language | **Java 25** (LTS); records, sealed types and virtual threads are fine to use. |
| Build | **Gradle 9.4** through the wrapper (`./gradlew`), Kotlin DSL, versions in `gradle/libs.versions.toml`. No Maven. |
| Framework | **Spring Boot 4.1** (Spring Framework 7): web, validation, actuator, security. |
| ISO 20022 | The `iso20022` package in the service (see below): Java classes generated from the 17 Nexus XSDs in `contracts/xsd` with JAXB 4, plus XSD validation and the Nexus rules. |
| Link to its IPS | Spring `RestClient` over mTLS to the Destination IPS operator (no Fabric: this participant is indirect). |
| Data | PostgreSQL 18 with Flyway migrations. |
| Tests | JUnit 5, Testcontainers (PostgreSQL), and contract tests that replay `contracts/samples`. |
| Local run | Docker Compose (`compose.yaml`). |

**Layout**

```text
destination-sap/
├── settings.gradle.kts        # include("service")
├── build.gradle.kts           # plugin versions and group; no code
├── gradle/libs.versions.toml  # one place for versions
├── gradlew, gradlew.bat, gradle/wrapper/
├── compose.yaml               # local PostgreSQL 18 (started by bootRun)
├── Dockerfile, .dockerignore  # container image of the service for the cloud
├── .gitignore, .gitattributes
├── contracts/                 # contract files only (no code)
│   ├── xsd/                   # the 17 Nexus XSDs
│   ├── samples/               # one valid sample message per XSD
│   ├── CONTRACTS.md, csv/, nexus_message_spec.json   # rules from the Nexus Message Specifications
│   └── tools/                 # Python: validate.py, gen_samples.py (no JDK needed)
├── service/                   # Spring Boot 4 application
│   ├── build.gradle.kts
│   ├── src/main/java/com/nexuspay/destsap/
│   │   ├── DestinationSapApplication.java
│   │   ├── iso20022/      # Nexus ISO 20022 code (same in every repo): XsdValidator, IsoXml, MessageIds, ExchangeRates, ...
│   │   ├── config/        # XsdValidator bean
│   │   ├── nexus/         # GET /api/nexus/messages: wiring check
│   │   ├── accounts/      # FXP accounts, ledger
│   │   ├── ipsconnector/  # link to destination-ips-operator
│   │   ├── review/        # payout review and approval (steps 7-8)
│   │   └── fxpapi/        # balances, statements, sweeps
│   ├── src/main/resources/
│   │   ├── application.yaml
│   │   └── db/migration/V1__message_log.sql   # audit log of every ISO 20022 message
│   └── src/test/java/...       # iso20022 tests over contracts/samples + full start with Testcontainers
└── docs/
```

**Build and run**

```bash
./gradlew build              # generates the classes from contracts/xsd, compiles, runs all tests (Docker needed)
./gradlew :service:bootRun   # starts PostgreSQL (compose.yaml) and the service on http://localhost:8086
curl localhost:8086/api/nexus/messages   # the 17 Nexus profiles, proves the wiring
```

**Run in the cloud.** `compose.yaml` is for local work only. For the cloud, the `Dockerfile` builds the service (JDK 25 + Gradle) into a small JRE 25 image that runs as a non-root user; push it to your registry and deploy it on any container platform (Kubernetes, ECS, Azure Container Apps, Cloud Run, ...) with a managed PostgreSQL.

```bash
docker build -t destination-sap .
docker run -p 8086:8086 -e DB_URL=jdbc:postgresql://<host>:5432/destination_sap \
  -e DB_USERNAME=<user> -e DB_PASSWORD=<secret> destination-sap
```

| Setting | Environment variable | Default (local) |
|---|---|---|
| Database | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (password from a secret) | `compose.yaml` database on port 5438 |
| HTTP port | `PORT` (set by platforms such as Cloud Run) | `8086` |
| Health probes | liveness `/actuator/health/liveness`, readiness `/actuator/health/readiness` | on |

**Contract files and code.** `contracts/` holds only the contract files. The code that uses them is the `iso20022` package inside the service; the build generates Java classes from `contracts/xsd` and copies the XSDs into the jar. The package gives you:

- generated classes per XSD, e.g. `iso20022.pacs008.inbound.Document`, read and written with `IsoXml.read` / `IsoXml.write` (both validate against the XSD);
- `XsdValidator`: picks the XSD from the message namespace and direction (an invalid inbound message means HTTP 400);
- `MessageIds`, `VerificationIds`, `Uetrs`, `NexusTime`: the 35-character IDs, UUID v4 and UTC millisecond timestamps;
- `ExchangeRates`: exactly 8 decimals for `PreAgrdXchgRate`, and destination amount rounded half-up (EUR 98.50 × 1.37740000 = SGD 135.67);
- `PaymentStatus`: the pacs.002 statuses and how Nexus forwards them (ACWP becomes ACCC; PDNG is not forwarded).

The `contracts/` folder and the `iso20022` package are the same in every participant repo (only the package prefix differs). When the shared rules change, update all of them together.

## 11. Milestones

1. FXP account ledger with limits.
2. Debit initiation from the Destination IPS.
3. Balance alerts and top-ups.
4. Reversals and reconciliation.

## 12. Acceptance criteria (definition of done)

- Debits never exceed available balance.
- Each payment debits the FXP account exactly once.
- Low-balance alert reaches the FXP before a payment is rejected for funds.

## 13. References

- NexusPay: Overview and Technical Specification (project document): https://claude.ai/artifact/K7BPGGMjGQBtAJqWFsUkBd
- Spec sections 11.5 (Settlement access provision, destination methods, liquidity), 11.4 (Payment processing)
- Nexus Payments Docs: https://docs.nexusglobalpayments.org
- Message guidelines and XSDs: https://docs.nexusglobalpayments.org/messaging-and-translation/message-guidelines-excel
- Data contract extract: [`contracts/CONTRACTS.md`](contracts/CONTRACTS.md), from `2026-10-29-Nexus-Message-Specifications-final.xlsx`
