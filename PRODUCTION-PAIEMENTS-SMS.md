# Passer en réel : paiements Wave / Orange Money et SMS

Le code des fournisseurs existe déjà et est désactivé tant que les clés ne sont pas renseignées.
Ce document liste ce qu'il faut obtenir, où le configurer et comment tester. Aucune clé ne doit
être écrite dans Git : tout passe par le fichier `.env` (ignoré par Git) ou les variables du serveur.

## 1. Paiements

| Fournisseur | Ce qu'il faut obtenir | Variables |
|---|---|---|
| Wave (Checkout API) | Compte marchand Wave Business, clé d'API, secret de signature des webhooks | `WAVE_ENABLED=true`, `WAVE_API_KEY`, `WAVE_WEBHOOK_SECRET` |
| Orange Money (WebPay) | Compte marchand, en-tête `Authorization` (Basic …) et clé marchande du portail développeur Orange | `ORANGE_MONEY_ENABLED=true`, `ORANGE_MONEY_AUTHORIZATION`, `ORANGE_MONEY_MERCHANT_KEY`, `ORANGE_MONEY_COUNTRY` (`dev` en sandbox, `sn` en production) |

Variables communes :
- `FRONTEND_URL` : adresse publique du site web (Wave y renvoie le client après le paiement).
- `PUBLIC_BASE_URL` : adresse publique du backend (utilisée pour les notifications des fournisseurs).
- `MOCK_PAYMENTS_ENABLED=false` en production (les paiements simulés réussissent sans argent).

Webhooks à déclarer chez les fournisseurs (HTTPS obligatoire, adresse publique du backend) :
- Wave : `https://<votre-domaine-api>/api/v1/payments/webhooks/wave`. Le backend refuse toute
  notification dont la signature `Wave-Signature` (HMAC-SHA256) est absente ou fausse, et refuse
  un succès dont le montant ne correspond pas au montant facturé.
- Orange Money : `https://<votre-domaine-api>/api/v1/payments/webhooks/orange`.

Le serveur n'expose à l'application (`GET /api/v1/payments/methods`) que les moyens réellement
configurés : tant qu'aucun n'est actif, l'application affiche « paiement en ligne pas encore
disponible ». L'application mobile ouvre la page de paiement renvoyée par le serveur
(`checkoutUrl`) puis relit le statut au retour.

Points d'attention avant l'ouverture au public :
1. **Webhook Orange Money non signé** : il est protégé uniquement par le jeton de notification
   (`notif_token`) propre à chaque paiement. À vérifier avec la documentation Orange (signature ou liste
   d'adresses IP autorisées) et à renforcer si possible.
2. **Retour après paiement Wave** : le client est renvoyé vers `FRONTEND_URL` (site web). Pour revenir
   directement dans l'application mobile, il faudra un lien profond (deep link) : non fait.
3. **Remboursements** : le backend enregistre les montants à rembourser et ceux déjà versés (`refund_amount`, `refunded_at`) ; je n'ai pas vérifié qu'il déclenche lui-même le virement chez Wave ou Orange : à confirmer avant l'ouverture.
4. Les frais, délais de versement et conditions varient selon le contrat marchand : à confirmer
   auprès de Wave et d'Orange avant de fixer les frais de réservation (`BOOKING_FEE`).

### Test de bout en bout (sandbox)
1. Renseigner les clés de test, `*_ENABLED=true`, redémarrer le backend.
2. `GET /api/v1/payments/methods` doit lister `WAVE` et/ou `ORANGE_MONEY`.
3. Depuis l'application : réserver, choisir le moyen, payer dans la page du fournisseur.
4. Vérifier : paiement `SUCCESS`, réservation confirmée, ligne dans la table `payments`.
5. Tester aussi un échec (annuler dans la page du fournisseur) et un montant altéré (le backend doit refuser).

## 2. SMS

Deux endroits envoient des SMS, configurés séparément :

| Où | Rôle | Configuration |
|---|---|---|
| Keycloak (module `sms-otp-spi`) | Code de vérification du numéro à l'inscription | variables du conteneur Keycloak, fichier `docker-compose.keycloak-sms.yml` |
| Backend | Notifications (réservation, annulation…) et vérification du numéro avant de réserver / publier | `SMS_ENABLED=true`, `SMS_PROVIDER` |

Fournisseurs gérés par les deux : `orange` (API SMS Orange Sénégal) ou `twilio`.
- Orange : `ORANGE_SMS_AUTHORIZATION`, `ORANGE_SMS_SENDER` (numéro expéditeur `tel:+221…` attribué par Orange).
- Twilio : `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_FROM`.
- Commun : `SMS_PROVIDER=orange` (ou `twilio`), `SMS_DEFAULT_COUNTRY_CODE=221`.

Avec `SMS_PROVIDER=log` (valeur par défaut), aucun SMS n'est envoyé : le code apparaît dans les
journaux de Keycloak (`docker compose logs keycloak`). Ne jamais laisser ce mode en production.

Tant que `SMS_ENABLED=false`, le backend n'exige pas de numéro vérifié pour réserver ou publier.
À mettre à `true` au lancement.

### Test
1. Renseigner les variables du fournisseur dans `.env`, puis
   `docker compose -f docker-compose.yml -f docker-compose.keycloak-sms.yml up -d --build`.
2. Créer un compte avec un vrai numéro : le SMS doit arriver en quelques secondes.
3. Contrôler le coût par SMS et fixer une limite de dépense chez le fournisseur.

## 3. Avant le lancement
- Un seul `.env` de production, hors Git, sauvegardé dans un gestionnaire de secrets.
- HTTPS partout (voir `deploy/nginx`), `SWAGGER_ENABLED=false`, `MOCK_PAYMENTS_ENABLED=false`.
- Déclaration préalable à la CDP (données personnelles) et entreprise immatriculée (NINEA/RCCM) :
  nécessaires pour ouvrir les comptes marchands (voir la feuille de route).
