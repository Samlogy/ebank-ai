package com.novabank.accounts.api;

import com.novabank.accounts.domain.Account;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Rib")
record RibDto(
        String holder,
        @Schema(example = "FR7630006000011234567890189") String iban,
        String bic,
        String bankName) {

    private static final String BANK_NAME = "NovaBank";

    static RibDto of(Account account, String holder) {
        return new RibDto(holder, account.iban().value(), account.bic(), BANK_NAME);
    }

    @Override
    public String toString() {
        return "RibDto[***]";
    }
}
