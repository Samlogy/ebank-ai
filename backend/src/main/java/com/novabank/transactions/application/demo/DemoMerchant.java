package com.novabank.transactions.application.demo;

import java.util.List;

/**
 * Commerçant fréquenté au hasard.
 *
 * @param label  libellé brut de la banque
 * @param weight fréquence relative
 * @param min    panier minimum, en centimes
 * @param max    panier maximum, en centimes
 */
record DemoMerchant(String name, String label, int weight, int min, int max) {

    static final List<DemoMerchant> ALL = List.of(
            // Alimentation
            new DemoMerchant("Carrefour City", "CB CARREFOUR CITY 1234 PARIS 15", 9, 600, 4500),
            new DemoMerchant("Monoprix", "CB MONOPRIX 0452 PARIS", 6, 500, 5000),
            new DemoMerchant("Lidl", "CB LIDL 2087 MONTREUIL", 5, 900, 5500),
            new DemoMerchant("Auchan", "CB AUCHAN 0311 BAGNOLET", 2, 2000, 8500),
            new DemoMerchant("Picard", "CB PICARD 0789 PARIS 12", 2, 1000, 3500),
            new DemoMerchant("Biocoop", "CB BIOCOOP VOLTAIRE PARIS", 2, 800, 3500),
            new DemoMerchant("Franprix", "CB FRANPRIX 5120 PARIS 11", 5, 400, 2500),
            new DemoMerchant("Boulangerie Paul", "CB PAUL GARE DE LYON", 10, 150, 950),
            new DemoMerchant("Boulangerie Moulin", "CB BOULANGERIE MOULIN PARIS", 10, 120, 850),
            // Restaurants
            new DemoMerchant("Starbucks", "CB STARBUCKS 3301 PARIS", 4, 350, 950),
            new DemoMerchant("McDonald's", "CB MCDONALDS 0672 PARIS", 4, 700, 1800),
            new DemoMerchant("Big Fernand", "CB BIG FERNAND PARIS 9", 2, 1300, 2400),
            new DemoMerchant("Uber Eats", "CB UBER EATS HELP.UBER.COM", 3, 1400, 3500),
            new DemoMerchant("Sushi Shop", "CB SUSHI SHOP PARIS 11", 1, 1800, 4000),
            new DemoMerchant("Le Petit Bistrot", "CB LE PETIT BISTROT PARIS", 2, 1500, 4500),
            // Transports
            new DemoMerchant("RATP", "CB RATP PARIS", 5, 215, 1690),
            new DemoMerchant("SNCF Connect", "CB SNCF CONNECT PARIS", 1, 1900, 9500),
            new DemoMerchant("Uber", "CB UBER TRIP HELP.UBER.COM", 3, 800, 2800),
            new DemoMerchant("TotalEnergies", "CB TOTALENERGIES RELAIS 4417", 2, 3000, 7000),
            new DemoMerchant("Vélib' Métropole", "CB VELIB METROPOLE", 2, 200, 930),
            // Achats
            new DemoMerchant("Amazon", "CB AMAZON PAYMENTS LUXEMBOURG", 4, 800, 6000),
            new DemoMerchant("Fnac", "CB FNAC TERNES PARIS", 1, 1000, 8000),
            new DemoMerchant("Decathlon", "CB DECATHLON 0518 PARIS", 1, 1000, 7000),
            new DemoMerchant("Ikea", "CB IKEA PARIS NORD 2", 1, 1500, 9500),
            new DemoMerchant("Zara", "CB ZARA RIVOLI PARIS", 1, 1500, 7000),
            new DemoMerchant("Leroy Merlin", "CB LEROY MERLIN 0132 IVRY", 1, 900, 8000),
            new DemoMerchant("Action", "CB ACTION 4120 PANTIN", 2, 300, 2200),
            // Santé
            new DemoMerchant("Pharmacie Centrale", "CB PHARMACIE CENTRALE PARIS", 2, 400, 3000),
            new DemoMerchant("Doctolib Dr Morel", "CB CABINET DR MOREL PARIS", 1, 3000, 6000),
            // Loisirs
            new DemoMerchant("UGC", "CB UGC CINE CITE BERCY", 2, 750, 2700),
            new DemoMerchant("Gibert Joseph", "CB GIBERT JOSEPH PARIS 6", 1, 700, 3500),
            new DemoMerchant("Steam", "CB STEAMGAMES.COM", 1, 500, 4000),
            new DemoMerchant("Airbnb", "CB AIRBNB HMQZ4T PAYMENTS", 1, 6000, 14000));
}
