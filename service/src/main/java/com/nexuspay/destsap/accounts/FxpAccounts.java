package com.nexuspay.destsap.accounts;

import com.nexuspay.destsap.config.ParticipantProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The FX providers' accounts at this SAP, in memory, with a separate book for demo traffic.
 *
 * <p>Step 8 of the Nexus flow: when the Destination IPS asks, the SAP checks the FX provider has the funds and
 * reserves them. The final pacs.002 then pays the reservation out (ACCC) or gives it back (anything else).
 */
@Component
public class FxpAccounts {

    /** The result of a funds check. */
    public enum Outcome { RESERVED, ALREADY_RESERVED, NO_SUCH_ACCOUNT, INSUFFICIENT_FUNDS }

    /** A line of an account's statement. */
    public record Entry(String uetr, String type, BigDecimal amount, String at) { }

    /** One book (live or demo). */
    public static final class Book {
        private final Map<String, BigDecimal> balances = new ConcurrentHashMap<>();
        private final Map<String, Reservation> reservations = new ConcurrentHashMap<>();
        private final Map<String, List<Entry>> statements = new ConcurrentHashMap<>();
        private final Clock clock;

        record Reservation(String account, BigDecimal amount) { }

        Book(Map<String, BigDecimal> seed, Clock clock) {
            balances.putAll(seed);
            this.clock = clock;
        }

        public synchronized Outcome reserve(String uetr, String account, BigDecimal amount) {
            if (reservations.containsKey(uetr)) {
                return Outcome.ALREADY_RESERVED;
            }
            BigDecimal balance = account == null ? null : balances.get(account);
            if (balance == null) {
                return Outcome.NO_SUCH_ACCOUNT;
            }
            if (amount == null || balance.compareTo(amount) < 0) {
                return Outcome.INSUFFICIENT_FUNDS;
            }
            balances.put(account, balance.subtract(amount));
            reservations.put(uetr, new Reservation(account, amount));
            log(account, uetr, "RESERVED", amount.negate());
            return Outcome.RESERVED;
        }

        /** ACCC: the reserved amount is paid out to the Destination PSP. */
        public synchronized boolean settle(String uetr) {
            Reservation r = reservations.remove(uetr);
            if (r == null) {
                return false;
            }
            log(r.account(), uetr, "PAID_OUT", BigDecimal.ZERO);
            return true;
        }

        /** Rejected or cancelled: the reservation goes back to the FX provider. */
        public synchronized boolean release(String uetr) {
            Reservation r = reservations.remove(uetr);
            if (r == null) {
                return false;
            }
            balances.merge(r.account(), r.amount(), BigDecimal::add);
            log(r.account(), uetr, "RELEASED", r.amount());
            return true;
        }

        public BigDecimal balance(String account) {
            return balances.get(account);
        }

        public BigDecimal reserved(String account) {
            return reservations.values().stream().filter(r -> r.account().equals(account))
                    .map(Reservation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public Map<String, BigDecimal> balances() {
            return new TreeMap<>(balances);
        }

        public List<Entry> statement(String account) {
            return List.copyOf(statements.getOrDefault(account, List.of()));
        }

        private void log(String account, String uetr, String type, BigDecimal amount) {
            statements.computeIfAbsent(account, k -> new ArrayList<>())
                    .add(new Entry(uetr, type, amount, clock.instant().toString()));
        }
    }

    private final Book live;
    private final Book demo;

    public FxpAccounts(ParticipantProperties properties, Clock clock) {
        this.live = new Book(properties.fxpAccounts(), clock);
        this.demo = new Book(properties.fxpAccounts(), clock);
    }

    public Book book(boolean demoMode) {
        return demoMode ? demo : live;
    }
}
