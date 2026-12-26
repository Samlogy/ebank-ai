package com.novabank.transactions.application.demo;

import java.time.Instant;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled créer les données au démarrage, si la base ne contient aucun client
 * @param until   fin des 12 mois d'historique ; par défaut maintenant. À fixer pour toujours obtenir les mêmes données
 */
@ConfigurationProperties("ebank.seed")
record SeedProperties(boolean enabled, Instant until) {
}
