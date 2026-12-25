package com.novabank.accounts.application;

import com.novabank.accounts.api.events.AccountOpened;
import com.novabank.accounts.api.events.RibViewed;
import com.novabank.accounts.domain.Account;
import com.novabank.accounts.domain.AccountLimitReachedException;
import com.novabank.accounts.domain.AccountNotFoundException;
import com.novabank.accounts.domain.AccountRepository;
import com.novabank.accounts.domain.AccountStatus;
import com.novabank.accounts.domain.AccountType;
import com.novabank.accounts.domain.Iban;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    /** Banque fictive. */
    private static final String BANK_CODE = "99999";
    private static final String BRANCH_CODE = "00001";

    private final AccountRepository accounts;
    private final LedgerCommands ledgerCommands;
    private final LedgerQueries ledgerQueries;
    private final ApplicationEventPublisher events;

    AccountService(AccountRepository accounts, LedgerCommands ledgerCommands, LedgerQueries ledgerQueries,
            ApplicationEventPublisher events) {
        this.accounts = accounts;
        this.ledgerCommands = ledgerCommands;
        this.ledgerQueries = ledgerQueries;
        this.events = events;
    }

    /** Sans effet si le client a déjà un compte courant : l'événement d'inscription peut être rejoué. */
    @Transactional
    public void openCheckingAccount(UUID customerId) {
        accounts.lockOpenings(customerId);
        if (canOpen(customerId, AccountType.CHECKING)) {
            open(customerId, AccountType.CHECKING);
        }
    }

    @Transactional
    public AccountView openSavingsAccount(UUID customerId) {
        accounts.lockOpenings(customerId);
        if (!canOpen(customerId, AccountType.SAVINGS)) {
            throw new AccountLimitReachedException(AccountType.SAVINGS);
        }
        return withBalance(open(customerId, AccountType.SAVINGS));
    }

    @Transactional(readOnly = true)
    public List<AccountView> list(UUID customerId) {
        List<Account> owned = accounts.findByCustomerIdOrderByOpenedAt(customerId);
        Map<UUID, Money> balances = ledgerQueries.balancesOf(
                owned.stream().map(Account::ledgerAccountId).collect(Collectors.toSet()));
        return owned.stream().map(account -> new AccountView(account, balances.get(account.ledgerAccountId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountView get(UUID customerId, UUID accountId) {
        return withBalance(find(customerId, accountId));
    }

    @Transactional
    public AccountView rename(UUID customerId, UUID accountId, String label) {
        Account account = find(customerId, accountId);
        account.rename(label);
        return withBalance(account);
    }

    /** Lecture tracée : c'est le seul endroit où l'IBAN complet sort de l'application. */
    @Transactional
    public Account viewRib(UUID customerId, UUID accountId) {
        Account account = find(customerId, accountId);
        events.publishEvent(new RibViewed(accountId, customerId, Instant.now()));
        return account;
    }

    private Account find(UUID customerId, UUID accountId) {
        return accounts.findByIdAndCustomerId(accountId, customerId).orElseThrow(AccountNotFoundException::new);
    }

    private boolean canOpen(UUID customerId, AccountType type) {
        return accounts.countByCustomerIdAndTypeAndStatusNot(customerId, type, AccountStatus.CLOSED)
                < type.maxPerCustomer();
    }

    private Account open(UUID customerId, AccountType type) {
        UUID id = UUID.randomUUID();
        UUID ledgerAccountId = ledgerCommands.openLedgerAccount(LedgerOwnerType.CUSTOMER_ACCOUNT, id, Account.EUR);
        Iban iban = Iban.french(BANK_CODE, BRANCH_CODE, accounts.nextAccountNumber());
        Account account = accounts.save(Account.open(id, customerId, type, iban, ledgerAccountId));
        events.publishEvent(new AccountOpened(id, customerId, type.name(), account.openedAt()));
        // Pas d'IBAN, même masqué : les numéros se suivent, 4 caractères suffiraient à retrouver le compte.
        log.info("Compte ouvert : id={}, type={}", id, type);
        return account;
    }

    private AccountView withBalance(Account account) {
        return new AccountView(account, ledgerQueries.balanceOf(account.ledgerAccountId()));
    }
}
