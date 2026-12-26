package com.novabank.transactions.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Critères de recherche, tous facultatifs ({@code null}) et cumulés.
 *
 * @param before exclu
 * @param text   cherché dans le libellé et la contrepartie
 */
public record TransactionFilter(UUID accountId, Instant from, Instant before, Direction direction,
        BigDecimal minAmount, BigDecimal maxAmount, String category, String text) {

    /** Un jour est celui du client, pas celui d'UTC : un achat à 0 h 30 le 2 mars n'est pas du 1er mars. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private static final int MAX_MONTHS = 24;

    public TransactionFilter {
        if (minAmount != null && maxAmount != null && minAmount.compareTo(maxAmount) > 0) {
            throw TransactionException.invalidAmountRange();
        }
    }

    /** @param to inclus ; sans lui, la période va jusqu'à aujourd'hui */
    public static TransactionFilter of(UUID accountId, LocalDate from, LocalDate to, Direction direction,
            BigDecimal minAmount, BigDecimal maxAmount, String category, String text) {
        if (isOutOfRange(from) || isOutOfRange(to)) {
            throw TransactionException.invalidPeriod();
        }
        if (from != null) {
            LocalDate end = to == null ? LocalDate.now(ZONE) : to;
            if (from.isAfter(end) && to != null || from.plusMonths(MAX_MONTHS).isBefore(end)) {
                throw TransactionException.invalidPeriod();
            }
        }
        return new TransactionFilter(accountId, startOf(from), to == null ? null : startOf(to.plusDays(1)), direction,
                minAmount, maxAmount, category, text);
    }

    /** PostgreSQL ne sait pas lire toutes les dates de Java : la réponse serait un 500. */
    private static boolean isOutOfRange(LocalDate day) {
        return day != null && (day.getYear() < 1900 || day.getYear() > 9999);
    }

    private static Instant startOf(LocalDate day) {
        return day == null ? null : day.atStartOfDay(ZONE).toInstant();
    }
}
