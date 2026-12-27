package com.novabank.payments.domain;

import com.novabank.shared.api.BusinessException;
import com.novabank.shared.api.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Contrôle d'un virement groupé ligne par ligne, sans rien enregistrer. Le solde et le plafond n'en font pas partie.
 *
 * @param total  somme des montants lisibles, même si d'autres lignes sont en erreur
 * @param lines  lignes prêtes à exécuter ; il en manque s'il y a des erreurs
 * @param errors toutes les erreurs, et pas seulement la première
 */
public record BulkTransferCheck(Money total, List<Line> lines, List<Finding> errors, List<Finding> warnings) {

    /** Ligne valide. */
    public record Line(UUID targetLedgerAccountId, String ibanMasked, Money amount, String label) {
    }

    /**
     * @param field   chemin dans la demande, à partir de 0, ex. {@code lines[3].iban}
     * @param code    code stable, ex. {@code BENEFICIARY_NOT_FOUND}
     * @param message explication pour le client, sans la valeur refusée
     */
    public record Finding(String field, String code, String message) {
    }

    public BulkTransferCheck {
        lines = List.copyOf(lines);
        errors = List.copyOf(errors);
        warnings = List.copyOf(warnings);
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    /** @param beneficiaries comptes trouvés, par {@link RequestedLine#iban()} */
    public static BulkTransferCheck of(UUID sourceLedgerAccountId, List<RequestedLine> requested,
            Map<String, Beneficiary> beneficiaries) {
        Money total = Money.of("0", "EUR");
        List<Line> lines = new ArrayList<>();
        List<Finding> errors = new ArrayList<>();
        List<Finding> warnings = new ArrayList<>();
        Map<UUID, Integer> firstLines = new HashMap<>();
        for (int i = 0; i < requested.size(); i++) {
            RequestedLine line = requested.get(i);
            Beneficiary beneficiary = beneficiaries.get(line.iban());
            Optional<BusinessException> refusal = refusal(sourceLedgerAccountId, beneficiary);
            if (refusal.isPresent()) {
                errors.add(finding(i, "iban", refusal.get().code(), refusal.get().getMessage()));
            } else {
                Integer first = firstLines.putIfAbsent(beneficiary.ledgerAccountId(), i);
                if (first != null) {
                    warnings.add(finding(i, "iban", "DUPLICATE_BENEFICIARY",
                            "Même bénéficiaire que la ligne " + (first + 1)));
                }
            }
            Optional<Money> amount = line.money();
            if (amount.isPresent()) {
                total = total.add(amount.get());
                if (refusal.isEmpty()) {
                    lines.add(new Line(beneficiary.ledgerAccountId(), beneficiary.ibanMasked(), amount.get(),
                            line.label()));
                }
            } else if (line.isPositive()) {
                errors.add(finding(i, "amount", "TOO_MANY_DECIMALS", "2 décimales au maximum"));
            } else {
                errors.add(finding(i, "amount", "INVALID_AMOUNT", "Montant invalide : nombre positif attendu, 13 chiffres au maximum avant la virgule"));
            }
        }
        return new BulkTransferCheck(total, lines, errors, warnings);
    }

    private static Optional<BusinessException> refusal(UUID source, Beneficiary beneficiary) {
        if (beneficiary == null) {
            return Optional.of(TransferException.beneficiaryNotFound());
        }
        if (beneficiary.ledgerAccountId().equals(source)) {
            return Optional.of(TransferException.sameAccount());
        }
        return beneficiary.own() && !beneficiary.active() ? Optional.of(TransferException.accountNotActive())
                : Optional.empty();
    }

    private static Finding finding(int index, String property, String code, String message) {
        return new Finding("lines[%d].%s".formatted(index, property), code, message);
    }
}
