package com.novabank.accounts.domain;

public enum AccountType {

    CHECKING("Compte courant", 1),
    SAVINGS("Compte épargne", 3);

    private final String defaultLabel;
    private final int maxPerCustomer;

    AccountType(String defaultLabel, int maxPerCustomer) {
        this.defaultLabel = defaultLabel;
        this.maxPerCustomer = maxPerCustomer;
    }

    public String defaultLabel() {
        return defaultLabel;
    }

    public int maxPerCustomer() {
        return maxPerCustomer;
    }
}
