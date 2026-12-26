package com.novabank.payments.application;

import com.novabank.shared.api.Money;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Demande de virement, déjà validée.
 *
 * @param sourcePocketId pocket du compte source à débiter, ou {@code null} pour le compte lui-même
 * @param label          libellé, ou {@code null}
 */
public record TransferOrder(UUID sourceAccountId, UUID sourcePocketId, Target target, Money amount, String label) {

    public sealed interface Target {
    }

    public record Iban(String value) implements Target {

        /** Sans la valeur : elle finirait dans les journaux. */
        @Override
        public String toString() {
            return "Iban[***]";
        }
    }

    public record OwnAccount(UUID accountId) implements Target {
    }

    public record OwnPocket(UUID pocketId) implements Target {
    }

    /** Empreinte de la demande : deux demandes différentes ne doivent pas partager une clé d'idempotence. */
    String fingerprint() {
        String beneficiary = switch (target) {
            case Iban(String iban) -> "IBAN:" + iban;
            case OwnAccount(UUID accountId) -> "ACCOUNT:" + accountId;
            case OwnPocket(UUID pocketId) -> "POCKET:" + pocketId;
        };
        // Le libellé est en dernier : c'est le seul champ libre, il ne peut pas imiter les autres.
        String content = String.join("|", sourceAccountId.toString(), String.valueOf(sourcePocketId), beneficiary,
                amount.amount().toPlainString(), amount.currency().getCurrencyCode(),
                label == null ? "-" : "+" + label);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Override
    public String toString() {
        return "TransferOrder[sourceAccountId=%s, amount=%s]".formatted(sourceAccountId, amount.amount());
    }
}
