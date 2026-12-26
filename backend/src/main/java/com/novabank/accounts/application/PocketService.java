package com.novabank.accounts.application;

import com.novabank.accounts.api.events.PocketClosed;
import com.novabank.accounts.api.events.PocketCreated;
import com.novabank.accounts.domain.Account;
import com.novabank.accounts.domain.AccountNotActiveException;
import com.novabank.accounts.domain.AccountNotFoundException;
import com.novabank.accounts.domain.AccountRepository;
import com.novabank.accounts.domain.AccountStatus;
import com.novabank.accounts.domain.Pocket;
import com.novabank.accounts.domain.PocketException;
import com.novabank.accounts.domain.PocketRepository;
import com.novabank.accounts.domain.PocketStatus;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PocketService {

    private final AccountRepository accounts;
    private final PocketRepository pockets;
    private final LedgerCommands ledgerCommands;
    private final LedgerQueries ledgerQueries;
    private final ApplicationEventPublisher events;

    PocketService(AccountRepository accounts, PocketRepository pockets, LedgerCommands ledgerCommands,
            LedgerQueries ledgerQueries, ApplicationEventPublisher events) {
        this.accounts = accounts;
        this.pockets = pockets;
        this.ledgerCommands = ledgerCommands;
        this.ledgerQueries = ledgerQueries;
        this.events = events;
    }

    /** @param goal objectif, ou {@code null} */
    @Transactional
    public PocketView create(UUID customerId, UUID accountId, String name, Money goal) {
        // Avant de compter et de comparer les noms : deux demandes simultanées passeraient sinon toutes les deux.
        accounts.lockCustomerAccounts(customerId);
        Account account = findAccount(customerId, accountId);
        if (account.status() != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException();
        }
        List<Pocket> active = activePockets(accountId);
        if (active.size() >= Pocket.MAX_PER_ACCOUNT) {
            throw PocketException.limitReached();
        }
        String stripped = name.strip();
        requireFreeName(active, stripped);
        UUID id = UUID.randomUUID();
        UUID ledgerAccountId = ledgerCommands.openLedgerAccount(LedgerOwnerType.POCKET, id, Account.EUR);
        Pocket pocket = pockets.save(Pocket.create(id, accountId, stripped, goal, ledgerAccountId));
        events.publishEvent(new PocketCreated(id, accountId, customerId, pocket.createdAt()));
        return withBalance(pocket);
    }

    /** {@code null} laisse le champ inchangé. */
    @Transactional
    public PocketView update(UUID customerId, UUID accountId, UUID pocketId, String name, Money goal) {
        accounts.lockCustomerAccounts(customerId);
        Pocket pocket = find(customerId, accountId, pocketId);
        String newName = name == null ? null : name.strip();
        if (newName != null && pocket.isActive() && !newName.equals(pocket.name())) {
            requireFreeName(activePockets(accountId), newName);
        }
        pocket.update(newName, goal);
        return withBalance(pocket);
    }

    /**
     * Sans effet si la pocket est déjà clôturée.
     * Un virement vers la pocket prend le même verrou : il passe avant, et la pocket n'est plus vide, ou il est refusé.
     */
    @Transactional
    public PocketView close(UUID customerId, UUID accountId, UUID pocketId) {
        accounts.lockCustomerAccounts(customerId);
        Pocket pocket = find(customerId, accountId, pocketId);
        PocketView view = withBalance(pocket);
        if (pocket.isActive()) {
            pocket.close(view.balance());
            events.publishEvent(new PocketClosed(pocketId, accountId, customerId, Instant.now()));
        }
        return view;
    }

    private Account findAccount(UUID customerId, UUID accountId) {
        return accounts.findByIdAndCustomerId(accountId, customerId).orElseThrow(AccountNotFoundException::new);
    }

    private Pocket find(UUID customerId, UUID accountId, UUID pocketId) {
        findAccount(customerId, accountId);
        return pockets.findByIdAndAccountId(pocketId, accountId).orElseThrow(PocketException::notFound);
    }

    private List<Pocket> activePockets(UUID accountId) {
        return pockets.findByAccountIdInAndStatusOrderByCreatedAt(List.of(accountId), PocketStatus.ACTIVE);
    }

    private static void requireFreeName(List<Pocket> active, String name) {
        if (active.stream().anyMatch(pocket -> pocket.name().equals(name))) {
            throw PocketException.nameTaken();
        }
    }

    private PocketView withBalance(Pocket pocket) {
        return new PocketView(pocket, ledgerQueries.balanceOf(pocket.ledgerAccountId()));
    }
}
