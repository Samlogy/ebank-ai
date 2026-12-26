package com.novabank.payments.domain;

public enum TransferKind {
    TRANSFER,
    /** Entre un compte et une pocket du même client : ni OTP ni plafond. */
    POCKET_MOVE
}
