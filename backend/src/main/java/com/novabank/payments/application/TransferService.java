package com.novabank.payments.application;

import com.novabank.accounts.api.AccountDirectory;
import com.novabank.accounts.api.PayableAccount;
import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.payments.api.events.TransferExecuted;
import com.novabank.payments.api.events.TransferPendingSca;
import com.novabank.payments.api.events.TransferRejected;
import com.novabank.payments.domain.IdempotencyStore;
import com.novabank.payments.domain.Transfer;
import com.novabank.payments.domain.TransferException;
import com.novabank.payments.domain.TransferKind;
import com.novabank.payments.domain.TransferRepository;
import com.novabank.payments.domain.TransferStatus;
import com.novabank.shared.api.BusinessException;
import com.novabank.shared.api.Money;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Virements d'un client. Ils passent un par un ({@link AccountDirectory#lock}) : l'idempotence, le plafond et la
 * clôture d'une pocket se contrôlent ainsi sans course entre deux demandes.
 */
@Service
public class TransferService {

    private static final String INSUFFICIENT_FUNDS = "INSUFFICIENT_FUNDS";
    private static final Duration LIMIT_WINDOW = Duration.ofHours(24);

    private final TransferRepository transfers;
    private final IdempotencyStore responses;
    private final AccountDirectory accounts;
    private final LedgerCommands ledger;
    private final PaymentProperties properties;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;
    private final JsonMapper json;

    TransferService(TransferRepository transfers, IdempotencyStore responses, AccountDirectory accounts,
            LedgerCommands ledger, PaymentProperties properties, ApplicationEventPublisher events,
            TransactionTemplate transactions, JsonMapper json) {
        this.transfers = transfers;
        this.responses = responses;
        this.accounts = accounts;
        this.ledger = ledger;
        this.properties = properties;
        this.events = events;
        this.transactions = transactions;
        this.json = json;
    }

    /**
     * @param strong le client s'est authentifié avec un code OTP
     * @return un virement {@code EXECUTED}, {@code REJECTED} faute de solde, ou {@code PENDING_SCA}
     */
    public TransferView create(UUID customerId, UUID key, TransferOrder order, boolean strong) {
        String hash = order.fingerprint();
        return rejectingWithoutFunds(
                () -> once(customerId, key, hash, () -> submit(customerId, order, strong)),
                () -> once(customerId, key, hash, () -> {
                    Transfer transfer = prepare(customerId, order);
                    reject(transfer, INSUFFICIENT_FUNDS);
                    return transfer;
                }));
    }

    /**
     * Exécute un virement en attente. Sans code OTP, il reste {@code PENDING_SCA}.
     * Un virement déjà terminé est renvoyé tel quel : un double clic est sans effet.
     */
    public TransferView confirm(UUID customerId, UUID transferId, boolean strong) {
        return rejectingWithoutFunds(
                () -> TransferView.from(completePending(customerId, transferId, strong)),
                () -> {
                    Transfer transfer = lockAndFind(customerId, transferId);
                    if (transfer.isPending()) {
                        reject(transfer, INSUFFICIENT_FUNDS);
                    }
                    return TransferView.from(transfer);
                });
    }

    @Transactional(readOnly = true)
    public TransferView get(UUID customerId, UUID transferId) {
        return TransferView.from(find(customerId, transferId));
    }

    /** Un refus du ledger annule la transaction : le virement refusé s'enregistre dans une seconde. */
    private TransferView rejectingWithoutFunds(Supplier<TransferView> attempt, Supplier<TransferView> rejection) {
        try {
            return transactions.execute(status -> attempt.get());
        } catch (BusinessException refused) {
            if (!INSUFFICIENT_FUNDS.equals(refused.code())) {
                throw refused;
            }
            return transactions.execute(status -> rejection.get());
        }
    }

    private TransferView once(UUID customerId, UUID key, String hash, Supplier<Transfer> action) {
        accounts.lock(customerId);
        Optional<IdempotencyStore.Response> known = responses.find(customerId, key);
        if (known.isPresent()) {
            if (!known.get().requestHash().equals(hash)) {
                throw TransferException.idempotencyKeyReused();
            }
            return json.readValue(known.get().body(), TransferView.class);
        }
        TransferView view = TransferView.from(transfers.save(action.get()));
        responses.save(customerId, key, new IdempotencyStore.Response(hash,
                view.status() == TransferStatus.PENDING_SCA ? 401 : 201, json.writeValueAsString(view)));
        return view;
    }

    private Transfer submit(UUID customerId, TransferOrder order, boolean strong) {
        Transfer transfer = prepare(customerId, order);
        if (exceedsDailyLimit(transfer)) {
            throw TransferException.dailyLimitExceeded();
        }
        if (transfer.kind() == TransferKind.TRANSFER && !strong
                && transfer.amount().amount().compareTo(properties.scaThreshold()) > 0) {
            transfer.awaitStrongAuthentication();
            events.publishEvent(new TransferPendingSca(transfer.id(), customerId, transfer.amount(), Instant.now()));
        } else {
            execute(transfer);
        }
        return transfer;
    }

    private Transfer prepare(UUID customerId, TransferOrder order) {
        PayableAccount source = source(customerId, order);
        PayableAccount target = switch (order.target()) {
            case TransferOrder.Iban(String iban) ->
                    accounts.findByIban(iban).orElseThrow(TransferException::beneficiaryNotFound);
            case TransferOrder.OwnAccount(UUID accountId) -> requireActive(accounts.ownAccount(customerId, accountId));
            case TransferOrder.OwnPocket(UUID pocketId) -> requireActive(accounts.ownPocket(customerId, pocketId));
        };
        boolean pocketMove = target.customerId().equals(customerId) && (source.pocket() || target.pocket());
        return Transfer.create(customerId, pocketMove ? TransferKind.POCKET_MOVE : TransferKind.TRANSFER,
                source.ledgerAccountId(), target.ledgerAccountId(), order.amount(), order.label());
    }

    private PayableAccount source(UUID customerId, TransferOrder order) {
        PayableAccount account = accounts.ownAccount(customerId, order.sourceAccountId());
        if (order.sourcePocketId() == null) {
            return requireActive(account);
        }
        PayableAccount pocket = accounts.ownPocket(customerId, order.sourcePocketId());
        if (!pocket.accountId().equals(account.accountId())) {
            throw TransferException.pocketNotInAccount();
        }
        return requireActive(pocket);
    }

    private static PayableAccount requireActive(PayableAccount account) {
        if (!account.active()) {
            throw TransferException.accountNotActive();
        }
        return account;
    }

    private Transfer completePending(UUID customerId, UUID transferId, boolean strong) {
        Transfer transfer = lockAndFind(customerId, transferId);
        if (!transfer.isPending()) {
            return transfer;
        }
        if (transfer.isOlderThan(properties.scaTimeout())) {
            transfer.expire();
        } else if (strong) {
            // La situation a pu changer depuis la demande.
            if (!accounts.isActive(transfer.sourceLedgerAccountId())) {
                reject(transfer, TransferException.accountNotActive().code());
            } else if (exceedsDailyLimit(transfer)) {
                reject(transfer, TransferException.dailyLimitExceeded().code());
            } else {
                execute(transfer);
            }
        }
        return transfer;
    }

    private Transfer lockAndFind(UUID customerId, UUID transferId) {
        accounts.lock(customerId);
        return find(customerId, transferId);
    }

    private Transfer find(UUID customerId, UUID transferId) {
        return transfers.findByIdAndCustomerId(transferId, customerId).orElseThrow(TransferException::notFound);
    }

    private boolean exceedsDailyLimit(Transfer transfer) {
        return transfer.kind() == TransferKind.TRANSFER
                && transfers.sumExecutedSince(transfer.customerId(), Instant.now().minus(LIMIT_WINDOW))
                        .add(transfer.amount().amount()).compareTo(properties.dailyLimit()) > 0;
    }

    private void execute(Transfer transfer) {
        Money amount = transfer.amount();
        UUID entryId = ledger.post(new NewJournalEntry(
                transfer.kind() == TransferKind.POCKET_MOVE ? JournalEntryType.POCKET_MOVE : JournalEntryType.TRANSFER,
                "TRANSFER", transfer.id(), transfer.label(),
                List.of(new PostingLine(transfer.sourceLedgerAccountId(), amount.negate()),
                        new PostingLine(transfer.targetLedgerAccountId(), amount)), Map.of()));
        transfer.execute(entryId);
        events.publishEvent(new TransferExecuted(transfer.id(), transfer.customerId(),
                transfer.sourceLedgerAccountId(), transfer.targetLedgerAccountId(), amount, transfer.executedAt()));
    }

    private void reject(Transfer transfer, String code) {
        transfer.reject(code);
        events.publishEvent(new TransferRejected(transfer.id(), transfer.customerId(), code, transfer.amount(),
                Instant.now()));
    }
}
