package com.novabank.customers.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

public class CustomerNotActiveException extends BusinessException {

    public CustomerNotActiveException() {
        super("CUSTOMER_NOT_ACTIVE", HttpStatus.FORBIDDEN, "Votre profil client n'est pas actif");
    }
}
