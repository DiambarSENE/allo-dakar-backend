# Revue de sécurité — Allo Dakar

Revue du code (backend Spring Boot, frontend Angular) réalisée sur l'état actuel du projet.
Limite : revue de code uniquement, sans test d'intrusion ni exécution contre un environnement réel.

## Corrigé dans cette version

| # | Gravité | Constat | Correctif |
|---|---------|---------|-----------|
| 1 | **Critique** | Le secret du client Keycloak `allo-dakar-backend-admin` était écrit en dur (valeur par défaut) dans `application.yml`. Ce compte peut gérer les utilisateurs et leurs rôles : quiconque lit le dépôt peut se donner le rôle ADMIN. | Valeur par défaut supprimée (aucun secret dans le code). **À faire : changer ce secret dans Keycloak** (il est dans l'historique git). |
| 2 | **Critique** | Le fournisseur de paiement « mock » validait n'importe quel paiement sans argent réel et restait actif partout : réservations gratuites possibles via l'API. | Désactivé par défaut (`app.payments.mock.enabled=false`), actif seulement en profil `dev` et `test`, explicitement `false` en `prod`, avec un avertissement au démarrage s'il est actif. |
| 3 | Élevée | Webhook Wave rejouable (pas de contrôle de date) et montant payé non vérifié. | Signature refusée au-delà de 5 min ; un succès dont le montant diffère de celui facturé n'est jamais confirmé. |
| 4 | Moyenne | Documentation Swagger / OpenAPI publique en production. | Désactivée par défaut, active seulement en `dev` (`SWAGGER_ENABLED`). |
| 5 | Moyenne | Pièces des conducteurs : type de fichier basé uniquement sur l'en-tête déclaré par le client (falsifiable). | Contrôle de la signature réelle du fichier (PDF, JPEG, PNG). |
| 6 | Moyenne | `GET /drivers/{id}` renvoyait le numéro et l'échéance du permis à n'importe quel utilisateur connecté. | Visibles uniquement par le conducteur lui-même et l'équipe (admin, service client). |
| 7 | Faible | Numéros de téléphone complets dans les journaux SMS. | Numéros masqués (3 derniers chiffres). |
| 8 | Faible | Redirection de paiement : URL du fournisseur non contrôlée côté navigateur. | Redirection acceptée uniquement vers une URL `https:`. |

## À traiter (non modifié ici)

1. **Profil par défaut = `dev`** (`SPRING_PROFILES_ACTIVE:dev`) : si la variable est oubliée en production, l'application tourne avec journaux SQL détaillés et configuration de développement. Fixer `SPRING_PROFILES_ACTIVE=prod` dans le déploiement (docker-compose, CI) et, idéalement, faire échouer le démarrage si le profil n'est pas explicite.
2. **Limitation de débit du chat public** : compteur en mémoire par instance (inefficace avec plusieurs serveurs) et basé sur `X-Forwarded-For` (falsifiable hors proxy de confiance). Utiliser une limite au niveau du proxy / de la passerelle et configurer `server.forward-headers-strategy`.
3. **Webhook Orange Money** : authentifié par le jeton secret `notif_token` (pas de signature). Acceptable, mais ne jamais le journaliser et, si possible, filtrer les adresses IP d'Orange.
4. **Carte bancaire** : aucune passerelle réelle n'est branchée ; elle n'apparaît en production que si un fournisseur de carte est intégré. Choisir un agrégateur (à vérifier : PayDunya, CinetPay…) qui couvre aussi Wave et Orange Money.
5. **Comptes d'équipe** : activer l'authentification à deux facteurs (MFA) dans Keycloak pour les rôles ADMIN, CUSTOMER_SERVICE et MODERATOR ; durée de vie courte des jetons.
6. **Journal d'audit** : consigner aussi l'attribution de rôles, les remboursements et les changements de statut de véhicule (actuellement partiel).
7. **Tests d'accès par rôle** : `SecurityAccessIntegrationTest` est entièrement commenté ; le réactiver (nécessite `spring-boot-starter-webmvc-test` dans `pom.xml`).
8. **Frontend** : poser une politique de contenu (CSP) et les en-têtes de sécurité (HSTS, X-Content-Type-Options) au niveau du serveur web (nginx). Dépendance `@angular/router` signalée par `npm audit` (déni de service **côté rendu serveur uniquement**, non exploitable ici car l'application n'utilise pas le SSR) : à mettre à jour en même temps que les autres paquets `@angular/*` (même version exacte pour tous), avec un nouveau `package-lock.json`.
9. **Données personnelles** : téléphone, pièces d'identité, permis. Prévoir durée de conservation, droit d'accès et de suppression ; vérifier les obligations de la loi sénégalaise sur les données personnelles avec un juriste.

## Points vérifiés et conformes

- Toutes les routes sont authentifiées par défaut ; seules des lectures publiques ciblées, le chat visiteur et les webhooks sont ouverts.
- Les routes `/admin`, `/moderation`, `/staff` et `/customer-service` sont filtrées par rôle côté serveur.
- Propriété des ressources vérifiée côté serveur (réservations, paiements, avis, véhicules, notifications).
- Montant d'un paiement calculé côté serveur (jamais pris du client).
- CORS configuré par liste d'origines ; `.env` et secrets exigés par variables d'environnement dans docker-compose.
- Aucun `innerHTML`, `bypassSecurityTrust*` ni `eval` dans le frontend.
- Photos de profil : route réservée aux utilisateurs connectés, 2 Mo maximum, signature du fichier vérifiée (JPEG, PNG, WebP), octets lus à part (jamais chargés dans les listes), en-tête `nosniff`.
