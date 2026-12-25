package com.novabank.accounts.api;

import jakarta.validation.constraints.NotNull;

record OpenAccountRequest(@NotNull OpenableType type) {

    /** Le compte courant s'ouvre tout seul à l'inscription. */
    enum OpenableType {
        SAVINGS
    }
}
