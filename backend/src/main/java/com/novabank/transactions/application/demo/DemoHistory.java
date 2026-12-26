package com.novabank.transactions.application.demo;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.shared.api.Money;
import com.novabank.transactions.application.demo.DemoOperation.Party;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Invente 12 mois d'opérations, dans l'ordre des dates.
 * Le hasard ne dépend que du client et du mois : un mois donné contient toujours les mêmes opérations,
 * quel que soit le jour où l'historique est créé.
 */
final class DemoHistory {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final long SEED = 20_260_101L;
    /** Par mois et par client, abonnements compris. */
    private static final int CARD_PAYMENTS = 60;
    private static final int CARD_VARIATION = 4;
    private static final long OPENING_BALANCE = 300_000;
    private static final int PAYDAY = 28;
    private static final List<String> SHARED_EXPENSES =
            List.of("Restaurant samedi", "Cadeau commun", "Courses du week-end", "Places de concert");
    private static final int TOTAL_WEIGHT = DemoMerchant.ALL.stream().mapToInt(DemoMerchant::weight).sum();

    private DemoHistory() {
    }

    static List<DemoOperation> until(Instant until) {
        ZonedDateTime end = until.atZone(PARIS);
        ZonedDateTime start = end.minusMonths(12);
        List<DemoOperation> operations = new ArrayList<>();
        YearMonth last = YearMonth.from(end);
        for (YearMonth month = YearMonth.from(start); !month.isAfter(last); month = month.plusMonths(1)) {
            for (DemoPerson person : DemoPerson.ALL) {
                addMonth(operations, person, month);
            }
            addSharedExpenses(operations, month);
        }
        operations.removeIf(operation -> !operation.at().isAfter(start.toInstant()) || operation.at().isAfter(until));
        for (DemoPerson person : DemoPerson.ALL) {
            operations.add(new DemoOperation(start.toInstant(), JournalEntryType.OTHER, Party.BANK_PAYROLL,
                    person.account(), euros(OPENING_BALANCE), "VIR OUVERTURE DE COMPTE",
                    Map.of(NewJournalEntry.COUNTERPARTY, "Ancienne banque")));
        }
        operations.sort(Comparator.comparing(DemoOperation::at));
        return operations;
    }

    private static void addMonth(List<DemoOperation> operations, DemoPerson person, YearMonth month) {
        Random random = random(month, DemoPerson.ALL.indexOf(person));
        operations.add(new DemoOperation(at(month, PAYDAY, 6, 0), JournalEntryType.SALARY, Party.BANK_PAYROLL,
                person.account(), euros(person.salary()), "VIR SALAIRE " + month,
                Map.of(NewJournalEntry.COUNTERPARTY, person.employer())));
        operations.add(new DemoOperation(at(month, 5, 7, 0), JournalEntryType.TRANSFER, person.account(),
                Party.BANK_MERCHANT_SETTLEMENT, euros(person.rent()), "PRLV LOYER " + month,
                Map.of(NewJournalEntry.COUNTERPARTY, person.landlord())));
        for (DemoPerson.Saving saving : person.savings()) {
            operations.add(new DemoOperation(at(month, PAYDAY, 18, 0), JournalEntryType.POCKET_MOVE, person.account(),
                    saving.pocket(), euros(saving.amount()), "Épargne " + saving.name(), Map.of()));
        }
        for (DemoPerson.Subscription subscription : person.subscriptions()) {
            operations.add(card(person, at(month, subscription.day(), 9, 0), subscription.amount(),
                    subscription.label(), subscription.merchant()));
        }
        int count = CARD_PAYMENTS - person.subscriptions().size()
                + between(random, -CARD_VARIATION, CARD_VARIATION + 1);
        for (int i = 0; i < count; i++) {
            DemoMerchant merchant = pick(random);
            Instant at = at(month, between(random, 1, month.lengthOfMonth() + 1), between(random, 8, 22),
                    random.nextInt(60));
            operations.add(card(person, at, between(random, merchant.min(), merchant.max() + 1), merchant.label(),
                    merchant.name()));
        }
    }

    /** Un ou deux virements par mois, dans un sens ou dans l'autre. */
    private static void addSharedExpenses(List<DemoOperation> operations, YearMonth month) {
        Random random = random(month, DemoPerson.ALL.size());
        int count = between(random, 1, 3);
        for (int i = 0; i < count; i++) {
            boolean fromAlice = random.nextBoolean();
            Instant at = at(month, between(random, 1, 28), between(random, 9, 21), random.nextInt(60));
            operations.add(new DemoOperation(at, JournalEntryType.TRANSFER, fromAlice ? Party.ALICE : Party.BOB,
                    fromAlice ? Party.BOB : Party.ALICE, euros(100L * between(random, 10, 60)),
                    SHARED_EXPENSES.get(random.nextInt(SHARED_EXPENSES.size())), Map.of()));
        }
    }

    private static DemoOperation card(DemoPerson person, Instant at, long amount, String label, String merchant) {
        return new DemoOperation(at, JournalEntryType.CARD_PAYMENT, person.account(), Party.BANK_MERCHANT_SETTLEMENT,
                euros(amount), label, Map.of(NewJournalEntry.MERCHANT, merchant));
    }

    private static DemoMerchant pick(Random random) {
        int position = random.nextInt(TOTAL_WEIGHT);
        for (DemoMerchant merchant : DemoMerchant.ALL) {
            position -= merchant.weight();
            if (position < 0) {
                return merchant;
            }
        }
        throw new IllegalStateException("Poids incohérents");
    }

    /** {@code Random} donne des débuts de suite voisins pour des graines voisines : la multiplication les éloigne. */
    private static Random random(YearMonth month, int stream) {
        return new Random(SEED ^ ((month.getYear() * 12L + month.getMonthValue()) * 10 + stream) * 0x9E3779B97F4A7C15L);
    }

    /** Borne haute exclue. Le JDK garantit la suite de {@code nextInt(borne)}, pas celle de {@code nextInt(a, b)}. */
    private static int between(Random random, int from, int to) {
        return from + random.nextInt(to - from);
    }

    private static Instant at(YearMonth month, int day, int hour, int minute) {
        return month.atDay(day).atTime(hour, minute).atZone(PARIS).toInstant();
    }

    private static Money euros(long cents) {
        return new Money(BigDecimal.valueOf(cents, 2), EUR);
    }
}
