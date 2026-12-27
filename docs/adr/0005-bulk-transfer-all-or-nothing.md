# ADR-0005 — Virement groupé : tout ou rien, en une seule écriture

- **Statut** : Proposé (accepté au merge de SPEC-006)
- **Date** : 2026-12-27

## Contexte
Un client paie jusqu'à 50 comptes en une opération (SPEC-006). Deux questions :
que faire si une ligne ne peut pas être payée, et comment l'enregistrer dans le ledger (ADR-0002) ?

## Options envisagées

### Une ligne échoue
1. **Tout ou rien** — le client corrige la ligne et renvoie le lot. Un seul état à comprendre et à rejouer. Une seule ligne fausse bloque les autres.
2. **Exécution partielle** — les lignes valides partent tout de suite. Il faut un état par ligne, une reprise des lignes en échec, et choisir lesquelles payer quand le solde ne suffit pas pour toutes.

### Écriture dans le ledger
| | A. Une écriture à N+1 postings | B. N écritures dans une transaction |
|---|---|---|
| Lisibilité | Un débit du total, comme le client l'a validé | N débits à regrouper par référence |
| Audit | Un `LedgerEntryPosted` pour une décision du client | N événements |
| Extourne | Le lot entier, d'un coup. Impossible pour une seule ligne | Ligne par ligne |
| Verrous | Tous pris ensemble, triés (ADR-0012) | Pris écriture par écriture : l'ordre n'est plus garanti, deux lots croisés peuvent se bloquer |
| Libellé | Un seul pour tous les bénéficiaires | Un par bénéficiaire |

## Décision
Tout ou rien, avec une seule écriture : un débit du total et un crédit par ligne.

Les verrous restent ceux de l'ADR-0012 : tous les comptes de l'écriture, triés par ID. SPEC-006 proposait de ne verrouiller que le compte source. Mais créditer un compte met à jour sa ligne `ledger_balance`, donc la verrouille de toute façon : autant le faire dans un ordre fixe.

## Conséquences
- ✅ Jamais de lot à moitié payé : l'atomicité est celle de l'écriture.
- ✅ Aucun changement dans le ledger.
- ⚠️ Pour rembourser une seule ligne, il faut un nouveau virement en sens inverse, pas une extourne.
- ⚠️ Chaque bénéficiaire voit le libellé du lot, pas celui de sa ligne. L'interface doit le dire.
- ⚠️ Un lot verrouille jusqu'à 51 soldes. Deux lots qui paient un même compte passent l'un après l'autre.
- 🔁 À revoir si des virements externes arrivent : une banque tierce peut refuser une ligne après coup.
