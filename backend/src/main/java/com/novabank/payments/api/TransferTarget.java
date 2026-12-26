package com.novabank.payments.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.novabank.payments.application.TransferOrder;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(name = "IBAN", value = TransferTarget.Iban.class),
        @JsonSubTypes.Type(name = "POCKET", value = TransferTarget.Pocket.class),
        @JsonSubTypes.Type(name = "OWN_ACCOUNT", value = TransferTarget.OwnAccount.class)})
@Schema(name = "TransferTarget", discriminatorProperty = "type",
        oneOf = {TransferTarget.Iban.class, TransferTarget.Pocket.class, TransferTarget.OwnAccount.class},
        discriminatorMapping = {
                @DiscriminatorMapping(value = "IBAN", schema = TransferTarget.Iban.class),
                @DiscriminatorMapping(value = "POCKET", schema = TransferTarget.Pocket.class),
                @DiscriminatorMapping(value = "OWN_ACCOUNT", schema = TransferTarget.OwnAccount.class)})
sealed interface TransferTarget {

    TransferOrder.Target toOrder();

    /** Les espaces et les minuscules sont acceptés, comme sur un RIB copié. */
    @Schema(name = "IbanTarget")
    record Iban(@NotNull @Size(max = 50) String iban) implements TransferTarget {

        @Override
        public TransferOrder.Target toOrder() {
            return new TransferOrder.Iban(iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT));
        }

        @Override
        public String toString() {
            return "Iban[***]";
        }
    }

    @Schema(name = "PocketTarget")
    record Pocket(@NotNull UUID pocketId) implements TransferTarget {

        @Override
        public TransferOrder.Target toOrder() {
            return new TransferOrder.OwnPocket(pocketId);
        }
    }

    @Schema(name = "OwnAccountTarget")
    record OwnAccount(@NotNull UUID accountId) implements TransferTarget {

        @Override
        public TransferOrder.Target toOrder() {
            return new TransferOrder.OwnAccount(accountId);
        }
    }
}
