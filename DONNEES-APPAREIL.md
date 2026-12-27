# Informations d'appareil : ce qui est enregistré et pourquoi

Objectif : pouvoir **retrouver un utilisateur** et repérer un compte utilisé sur plusieurs appareils
(fraude, litige, compte piraté). Rien d'autre.

## Ce que l'application envoie (POST `/api/v1/users/me/devices`)
Une fois connecté, à chaque lancement de l'appli :

| Donnée | Exemple | Remarque |
|---|---|---|
| `installId` | `9f3c…` (32 caractères) | Tiré au hasard à l'installation, **pas** un identifiant matériel. Il change si l'appli est réinstallée. |
| `platform` | `ANDROID` | |
| `brand`, `model` | `samsung`, `SM-A546B` | |
| `osVersion` | `Android 14 (SDK 34)` | |
| `appVersion` | `1.0.0` | |
| `locale` | `fr_FR` | |

Le serveur ajoute la **dernière adresse IP** et les dates de première et dernière visite.

Volontairement **non collectés** : IMEI, numéro de série, adresse MAC, identifiant publicitaire,
contacts, position GPS. Google Play interdit les identifiants matériels permanents pour ce type d'usage.

## Où c'est stocké
Table `user_devices` (migration `V28`), une ligne par couple (utilisateur, installation).

## Comment retrouver un utilisateur (administrateur uniquement)
- `GET /api/v1/admin/users/{id}/devices` : les appareils d'un compte, le plus récent d'abord.
- `GET /api/v1/admin/devices/{installId}/users` : tous les comptes vus sur une même installation
  (utile si quelqu'un recrée un compte après une suspension).

Ces deux routes passent par `/api/v1/admin/**`, donc réservées au rôle ADMIN.

## À faire avant la mise en production
- Mentionner ces données, leur finalité (sécurité du compte, prévention de la fraude) et leur durée de
  conservation dans la **politique de confidentialité** (loi sénégalaise n° 2008-12 sur les données
  personnelles, déclaration à la CDP) et dans la fiche Play Store (« Sécurité des données »).
- L'écran de connexion de l'appli affiche déjà une phrase d'information.
- Fixer une durée de conservation (par exemple 12 mois après la dernière visite) et prévoir la purge.
- Derrière un reverse proxy (Nginx), l'adresse IP enregistrée est celle du proxy tant que Tomcat n'est pas
  configuré pour lire `X-Forwarded-For` (`server.forward-headers-strategy=native`). À régler au déploiement.

## Suppression du compte
`DELETE /api/v1/users/me` (bouton « Supprimer mon compte » de l'appli) efface les lignes `user_devices` du
compte, avec ses notifications, ses codes SMS, sa photo et ses documents de conducteur ; nom, e-mail, téléphone,
date de naissance et région sont remplacés par des valeurs neutres (`users.anonymized_at` renseigné), le compte
Keycloak est supprimé. Les réservations et paiements restent, sans nom lisible. Refusé tant qu'une réservation,
un trajet ou un remboursement est en cours.
