package com.novabank.accounts.application;

import com.novabank.customers.api.events.CustomerRegistered;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Ouvre le compte courant de chaque nouveau client. */
@Component
class CustomerRegisteredListener {

    private final AccountService accounts;

    CustomerRegisteredListener(AccountService accounts) {
        this.accounts = accounts;
    }

    @ApplicationModuleListener
    void on(CustomerRegistered event) {
        accounts.openCheckingAccount(event.customerId());
    }
}
