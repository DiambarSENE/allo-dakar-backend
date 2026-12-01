# Proxy Nginx : TLS et limitation de débit

> Gabarit **non testé** (je n'ai pu lancer ni Nginx ni Docker). Avant usage : `docker run --rm -v "$PWD/deploy/nginx:/etc/nginx/conf.d:ro" nginx:1.27-alpine nginx -t`
> ou `nginx -t` sur le serveur.

## Ce que fait la configuration

| Cible | Limite par IP | Pourquoi |
|-------|---------------|----------|
| Envoi du formulaire d'inscription Keycloak | 3 / min (rafale 2) | Chaque inscription envoie un SMS payant |
| Connexion, saisie / renvoi du code SMS, mot de passe oublié | 10 / min (rafale 5) | Force brute, abus des SMS |
| Code SMS demandé depuis « Mon profil » | 5 / min (rafale 2) | Coût SMS (le backend limite aussi à 5 par heure) |
| Chat public des visiteurs | 2 / min (rafale 3) | Spam (le backend limite aussi à 5 par 10 min) |
| Le reste de l'API / de Keycloak / du site | 20 requêtes/s (rafale 60-100) | Protection générale |
| Webhooks Wave / Orange Money | aucune | Les fournisseurs rejouent en cas d'échec |

Dépassement = réponse **HTTP 429**. Seules les requêtes **POST** comptent pour les quotas d'inscription, de connexion, de code SMS
et de chat : afficher une page ne consomme rien.

## Mise en place

1. Domaines (adaptez-les dans `allo-dakar.conf`) : `allodakar.sn`, `api.allodakar.sn`, `auth.allodakar.sn` — ceux de `environment.production.ts`.
2. Certificat TLS : `certbot certonly --standalone -d allodakar.sn -d api.allodakar.sn -d auth.allodakar.sn`.
3. `docker compose -f docker-compose.yml -f docker-compose.proxy.yml up -d`.
4. En production, **ne publiez plus** les ports du backend et de Keycloak vers l'extérieur (retirez leurs `ports:`), pour que tout passe par le proxy.
5. Console Keycloak : décommentez les lignes `allow` / `deny` du bloc `/admin/` pour la réserver à votre réseau.

## Points d'attention

- **Adresse IP réelle** : le proxy *remplace* `X-Forwarded-For` par l'IP vue (`$remote_addr`). Sans cela, un visiteur pourrait
  falsifier l'en-tête et contourner la limite du chat. Ne publiez donc jamais le backend directement sur Internet.
- **Réseaux partagés (NAT, opérateurs mobiles)** : plusieurs utilisateurs peuvent partager une IP. Les quotas d'inscription (3/min)
  restent larges pour des humains ; augmentez-les si vous voyez des 429 légitimes.
- Ajustez les débits après observation du trafic réel, et surveillez le nombre de SMS envoyés.
