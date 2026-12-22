# Numéro de téléphone vérifié par SMS à la création du compte (Keycloak)

> **État : écrit mais non compilé ni testé.** L'extension Keycloak (`keycloak/sms-otp-spi`) a été rédigée d'après
> l'API de Keycloak 26.0 sans pouvoir la compiler ni la lancer. Faites un premier test complet en environnement de
> développement (étape 5) avant tout usage réel.

## Inscription progressive (recommandée)

L'étape **« AndeTukki — inscription progressive »** (`ProgressiveRegistration`, gabarit `register-progressive.ftl`)
remplace le formulaire d'inscription standard par 4 écrans :

1. **Identité** : prénom, nom, téléphone, et la case reCAPTCHA. Le CAPTCHA est vérifié **avant** l'envoi du SMS.
2. **Code SMS** : code à 6 chiffres (10 min, 5 essais, renvoi toutes les 60 s, 3 envois par session). On peut revenir
   pour corriger le numéro.
3. **Profil** : `PASSENGER` ou `DRIVER`. Le choix est enregistré dans l'attribut `accountType`. Il **ne donne pas** le rôle
   DRIVER : ce rôle reste attribué par le backend après validation des documents.
4. **Compte** : e-mail **facultatif**, mot de passe et confirmation (politique de mot de passe du realm appliquée).

Le compte n'est créé qu'à la fin, avec le numéro déjà vérifié. Son nom d'utilisateur est le numéro sans « + »
(ex. `221771234567`) : on se connecte avec son téléphone (ou son e-mail s'il en a donné un).

### Appliquer d'un coup sur un realm existant (script)

`--import-realm` ne lit `realm-export.json` qu'à la **création** du realm : un realm déjà créé ne reçoit ni le nom
« AndeTukki » ni l'inscription progressive. Le script `keycloak/setup-registration.ps1` applique les étapes 1 à 5
ci-dessous par l'API d'administration, **sans rien supprimer** (comptes conservés) et sans risque si on le relance :

```powershell
powershell -ExecutionPolicy Bypass -File keycloak\setup-registration.ps1
```

Il demande l'identifiant et le mot de passe admin de Keycloak (jamais enregistrés). Les clés reCAPTCHA restent à régler
à part (variables du conteneur). Les étapes manuelles ci-dessous servent de référence ou de secours.

### Mise en place (console, realm *allo-dakar*)

1. Construire Keycloak avec l'extension (étape 1 ci-dessous) ; *Login theme* = `allo-dakar`.
2. **Realm settings → Login** : désactiver *Email as username* (sinon un compte sans e-mail est impossible).
3. **Realm settings → User profile** : attribut `email` → décocher **Required** (sinon Keycloak redemande l'e-mail à la
   première connexion). Ajouter l'attribut `accountType` (vue/édition : *admin* seulement). Supprimer l'attribut `roles`
   s'il a été ajouté au profil pour l'ancien formulaire.
4. **Authentication → Flows → Create flow** « inscription andetukki » (*Basic flow*) → **Add step** → « AndeTukki —
   inscription progressive » → **Required**. Engrenage : clés reCAPTCHA v2 (ou variables `RECAPTCHA_SITE_KEY`,
   `RECAPTCHA_SECRET`, `RECAPTCHA_USE_NET` du conteneur Keycloak ; sans clé, pas de CAPTCHA).
5. Menu ⋮ du flux → **Bind flow** → *Registration flow*.
6. **Realm settings → Security defenses → Headers → Content-Security-Policy**, valeur exacte :
   `frame-src 'self' https://www.google.com https://www.recaptcha.net; frame-ancestors 'self'; object-src 'none';`
7. L'action requise « verify-phone-sms » peut rester activée : elle ne concerne plus que les anciens comptes et les
   changements de numéro.

Limite : un utilisateur sans e-mail ne peut pas utiliser « Mot de passe oublié » (envoi par e-mail).

## Ancien fonctionnement (formulaire standard + action requise)

1. À l'inscription, le formulaire Keycloak demande un **numéro de téléphone obligatoire**.
2. Juste après la création du compte, l'**action requise « verify-phone-sms »** envoie un **code à 6 chiffres par SMS**.
   Le compte ne peut pas poursuivre sans le bon code (10 min de validité, 5 essais, renvoi toutes les 60 s, 3 envois maximum
   par session). Le code n'est jamais stocké en clair.
3. Keycloak enregistre `phoneNumberVerified=true` et le numéro vérifié. Les mappers du scope standard `phone` les exposent
   dans le jeton (`phone_number`, `phone_number_verified`).
4. À la première connexion, le **backend reprend ce numéro et le marque vérifié** (aucun code supplémentaire à saisir).
5. Si l'utilisateur modifie son numéro (Keycloak ou « Mon profil »), il doit le revérifier par SMS.

La vérification par SMS **dans l'application** (« Mon profil ») reste en place pour les comptes créés avant cette extension
et pour les changements de numéro faits côté application.

## Mise en route

### 1. Construire et lancer Keycloak avec l'extension
```
docker compose -f docker-compose.yml -f docker-compose.keycloak-sms.yml up --build
```
L'image est construite depuis `keycloak/sms-otp-spi/Dockerfile` (compilation Maven incluse). Variables de l'envoi de SMS
(mêmes noms que le backend) : `SMS_PROVIDER` (`log` | `twilio` | `orange`), `TWILIO_*`, `ORANGE_SMS_*`,
`SMS_DEFAULT_COUNTRY_CODE`. Avec `log`, le code est écrit dans les journaux de Keycloak (développement).

### 2. Console Keycloak (realm *allo-dakar*)

1. **Realm settings → Themes → Login theme** : `allo-dakar`.
2. **Realm settings → User profile → JSON editor** : ajouter ces trois attributs.
```json
{
  "name": "phoneNumber",
  "displayName": "Téléphone",
  "validations": { "pattern": { "pattern": "^[+0-9 ().-]{9,20}$", "error-message": "Numéro de téléphone invalide" } },
  "required": { "roles": ["user"] },
  "permissions": { "view": ["admin", "user"], "edit": ["admin", "user"] },
  "annotations": { "inputType": "html5-tel" }
},
{
  "name": "phoneNumberVerified",
  "displayName": "Téléphone vérifié",
  "permissions": { "view": ["admin"], "edit": ["admin"] }
},
{
  "name": "phoneVerifiedNumber",
  "displayName": "Numéro vérifié",
  "permissions": { "view": ["admin"], "edit": ["admin"] }
}
```
3. **Authentication → Required actions** : activer « AndeTukki — vérification du téléphone par SMS » et cocher
   **Set as default action** (tout nouvel utilisateur la reçoit).
4. **Clients → (client Angular) → Client scopes** : ajouter le scope **phone** en *Default*. Vérifier dans *Client scopes →
   phone → Mappers* que `phoneNumber → phone_number` et `phoneNumberVerified → phone_number_verified` existent.

### 3. Backend
Aucune configuration : il lit déjà `phone_number` et `phone_number_verified`. Les comptes existants gardent la vérification
dans « Mon profil ». Voir `PHONE_VERIFICATION_REQUIRED` (`.env.example`).

### 4. Double authentification de connexion de l'équipe (TOTP, natif Keycloak)
Authentication → Flows → copier *browser* → sous-flux conditionnel « Condition – User Role » (ADMIN, CUSTOMER_SERVICE,
MODERATOR) + « OTP Form » (*Required*) → lier comme *Browser flow*. Le TOTP (application d'authentification) est plus sûr
que le SMS pour des comptes à privilèges.

### 5. Test de bout en bout (développement)
1. `SMS_PROVIDER=log`, créer un compte via le formulaire d'inscription.
2. Lire le code dans les journaux : `docker compose logs keycloak | grep "SMS (simulation)"`.
3. Saisir le code, terminer l'inscription, se connecter à l'application : « Mon profil » doit afficher **Vérifié ✓**.
4. Tester : mauvais code (5 essais), code expiré, renvoi trop rapide, numéro modifié.

## CAPTCHA à l'inscription (anti-robots, protège la facture SMS)

Le code SMS n'est envoyé qu'**après** la création du compte : un CAPTCHA sur le formulaire d'inscription empêche donc les robots
d'atteindre l'envoi de SMS. Keycloak intègre **Google reCAPTCHA v2** (case à cocher) sans extension :

1. Créez une clé **reCAPTCHA v2 « Je ne suis pas un robot »** sur https://www.google.com/recaptcha/admin avec vos domaines
   (`auth.allodakar.sn`, et `localhost` pour le développement). Vous obtenez une *clé de site* et une *clé secrète*.
2. Console Keycloak → **Authentication → Flows** → copiez le flux **registration** (ex. « registration allo-dakar »).
3. Dans le sous-flux **registration form**, **Add step** → « reCAPTCHA » → réglez-le sur **Required**, puis l'engrenage :
   *Recaptcha Site Key* et *Recaptcha Secret* (cochez *Use recaptcha.net* si Google est lent dans votre pays).
4. Menu ⋮ du flux → **Bind flow** → *Registration flow*.
5. **Realm settings → Security defenses → Headers → Content-Security-Policy** : ajoutez les domaines **dans** `frame-src`
   (sinon la case n'apparaît pas) :
   `frame-src 'self' https://www.google.com https://www.recaptcha.net; frame-ancestors 'self'; object-src 'none';`

### Pourquoi la case reCAPTCHA ne fonctionnait pas (constaté le 20/12/2026 sur Keycloak local)

- **CSP mal écrite** : l'en-tête valait `frame-src 'self'; frame-ancestors 'self'; object-src 'none';https://www.google.com`.
  Le domaine, ajouté après le dernier `;`, ne fait partie d'aucune directive : le navigateur bloquait la case
  (console : *Refused to frame … because it violates … frame-src 'self'*).
- **recaptcha.net non autorisé** : avec *Use recaptcha.net* coché, la case vient de `www.recaptcha.net`, absent de la CSP.
- **Émulateur Android (`10.0.2.2`)** : Google répond *Invalid domain for site key*. Une adresse IP ne peut pas être
  déclarée comme domaine d'une clé reCAPTCHA. Solutions : `adb reverse tcp:8080 tcp:8080` puis ouvrir Keycloak par
  `localhost` sur l'émulateur, ou une clé de **développement** distincte avec la vérification du domaine désactivée
  (console reCAPTCHA → *Vérifier l'origine des solutions reCAPTCHA* décoché), ou les clés de test ci-dessous.
- La clé doit être de type **v2 « Je ne suis pas un robot »** (une clé v3 ou Enterprise affiche *Invalid key type*).
6. Test : la page d'inscription affiche la case ; sans la cocher, l'inscription est refusée.

Clés de **test** de Google (réussissent toujours, développement uniquement, jamais en production) :
site `6LeIxAcTAAAAAJcZVRqyHh71UMIEGNQ_MXjiZKhI`, secrète `6LeIxAcTAAAAAGG-vFI1TnRWxMZNFuojJ4WifJWe`.

D'autres CAPTCHA (hCaptcha, Cloudflare Turnstile) demandent une extension Keycloak supplémentaire.

La **limitation de débit** (inscription, connexion, code SMS, chat) se règle dans le proxy : voir `deploy/nginx/README.md`.

## Points de vigilance

- **Coût et abus (SMS pumping).** Chaque inscription déclenche un SMS : activez le CAPTCHA (section ci-dessus), la limitation
  de débit du proxy (`deploy/nginx`) et surveillez le volume de SMS envoyés.
- **Version.** `pom.xml` vise Keycloak `26.0.8` : alignez `keycloak.version` sur l'image réellement utilisée.
- **Faux numéros.** Le code prouve la possession du numéro à l'instant T, pas l'identité de la personne.
- **SMS vs TOTP.** Le SMS peut être détourné (échange de carte SIM) : à réserver à la preuve du numéro, pas à protéger
  l'accès des comptes d'équipe.
