package com.novabank.transactions.application.demo;

import com.novabank.accounts.api.AccountOpening;
import com.novabank.accounts.api.PayableAccount;
import com.novabank.customers.api.CustomerRegistration;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.shared.api.Money;
import com.novabank.transactions.application.demo.DemoOperation.Party;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Currency;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Crée Alice, Bob et 12 mois d'historique dans une base sans client.
 * Crée de l'argent : deux conditions, le profil {@code dev} et la propriété, l'empêchent de tourner ailleurs.
 */
@Component
@Profile("dev")
@ConditionalOnBooleanProperty("ebank.seed.enabled")
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final String REFERENCE = "DEMO";
    private static final int BATCH = 50;

    private final SeedProperties properties;
    private final CustomerRegistration customers;
    private final AccountOpening accounts;
    private final LedgerCommands ledger;
    private final EntityManager entities;

    DemoDataSeeder(SeedProperties properties, CustomerRegistration customers, AccountOpening accounts,
            LedgerCommands ledger, EntityManager entities) {
        this.properties = properties;
        this.customers = customers;
        this.accounts = accounts;
        this.ledger = ledger;
        this.entities = entities;
    }

    /** Une seule transaction : un arrêt en cours de route laisse la base vide, et le démarrage suivant recommence. */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (customers.hasCustomers()) {
            log.info("Données de démonstration non créées : la base contient déjà des clients");
            return;
        }
        Map<Party, UUID> ledgerAccounts = openAccounts();
        List<DemoOperation> operations =
                DemoHistory.until(properties.until() == null ? Instant.now() : properties.until());
        for (int i = 0; i < operations.size(); i++) {
            post(operations.get(i), ledgerAccounts);
            if (i % BATCH == 0) {
                // Sinon Hibernate revérifie à chaque requête toutes les écritures déjà passées.
                entities.flush();
                entities.clear();
            }
        }
        log.info("Données de démonstration créées : {} écritures", operations.size());
    }

    private Map<Party, UUID> openAccounts() {
        Map<Party, UUID> opened = new EnumMap<>(Party.class);
        for (Party bank : List.of(Party.BANK_MERCHANT_SETTLEMENT, Party.BANK_PAYROLL)) {
            opened.put(bank, ledger.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, uuid(bank.name()), EUR));
        }
        for (DemoPerson person : DemoPerson.ALL) {
            UUID customerId = customers.register(person.subject(), person.username(), person.email(),
                    person.firstName(), person.lastName());
            PayableAccount account = accounts.openCheckingAccount(customerId);
            opened.put(person.account(), account.ledgerAccountId());
            for (DemoPerson.Saving saving : person.savings()) {
                opened.put(saving.pocket(), accounts.createPocket(customerId, account.accountId(), saving.name(),
                        new Money(BigDecimal.valueOf(saving.goal(), 2), EUR)).ledgerAccountId());
            }
        }
        return opened;
    }

    private void post(DemoOperation operation, Map<Party, UUID> ledgerAccounts) {
        ledger.post(new NewJournalEntry(operation.type(), REFERENCE, uuid(operation.toString()), operation.label(),
                List.of(new PostingLine(ledgerAccounts.get(operation.from()), operation.amount().negate()),
                        new PostingLine(ledgerAccounts.get(operation.to()), operation.amount())),
                operation.metadata(), operation.at()));
    }

    /** Le même identifiant à chaque création. */
    private static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("ebank.seed:" + name).getBytes(StandardCharsets.UTF_8));
    }
}
