package com.novabank.ledger.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.util.UUID;

/** Projection : somme des postings d'un compte, à jour à chaque écriture. Seule donnée modifiable du ledger. */
@Entity
@Table(schema = "ledger", name = "ledger_balance")
public class LedgerBalance {

    @Id
    private UUID ledgerAccountId;
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ledger_account_id")
    private LedgerAccount account;
    @Column(precision = 19, scale = 4)
    private BigDecimal balance;
    @Version
    private Long version;

    protected LedgerBalance() {
    }

    public static LedgerBalance zero(LedgerAccount account) {
        LedgerBalance balance = new LedgerBalance();
        balance.account = account;
        balance.balance = BigDecimal.ZERO;
        return balance;
    }

    /** À appeler sur une ligne verrouillée : le contrôle de solde ne vaut rien sinon. */
    public void apply(JournalEntry entry) {
        Money updated = entry.movements().stream()
                .filter(movement -> movement.ledgerAccountId().equals(account.id()))
                .map(Movement::amount)
                .reduce(amount(), Money::add);
        if (updated.amount().signum() < 0 && !account.canBeNegative()) {
            throw LedgerException.insufficientFunds();
        }
        balance = updated.amount();
    }

    public Money amount() {
        return new Money(balance, account.currency());
    }
}
