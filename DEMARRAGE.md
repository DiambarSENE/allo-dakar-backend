# Démarrer Allo Dakar (Docker, bases de données, Keycloak)

> Les fichiers Docker ont été ajustés sans pouvoir être lancés dans mon environnement : au premier démarrage,
> suivez la section « Si ça ne marche pas » en cas de souci.

## Les adresses à retenir

| Service | Adresse | Remarque |
|---------|---------|----------|
| Frontend (Angular) | http://localhost:4200 | `npm start` |
| Backend (API) | http://localhost:8081/api/v1 | Swagger : http://localhost:8081/swagger-ui.html (profil `dev`) |
| Keycloak (connexion, console admin) | http://localhost:8080 | admin : `KEYCLOAK_ADMIN` / `KEYCLOAK_ADMIN_PASSWORD` |
| PostgreSQL application | localhost:5432 | base `allo_dakar` |

Ces ports sont ceux que le frontend attend (`src/environments/environment.ts`).

## 0. Préparer le fichier `.env` (une seule fois)

Dans le dossier du **backend** :

```bash
cp .env.example .env
```

Puis, dans `.env`, au minimum :

```properties
# Base de données (ces valeurs correspondent aux valeurs par défaut du profil dev)
POSTGRES_DB=allo_dakar
POSTGRES_USER=postgres
POSTGRES_PASSWORD=sene

# Keycloak
KEYCLOAK_ADMIN_PASSWORD=choisissez-un-mot-de-passe
KEYCLOAK_DB_PASSWORD=choisissez-un-mot-de-passe

# Secret du client « allo-dakar-backend-admin » : MÊME valeur ici ET dans keycloak/realm-export.json (champ "secret")
KEYCLOAK_ADMIN_CLIENT_SECRET=une-longue-valeur-aleatoire
```

Générez le secret avec `openssl rand -hex 32`, puis collez **la même valeur** dans `keycloak/realm-export.json`
(client `allo-dakar-backend-admin`, champ `"secret"`). Les rôles et la suspension d'un utilisateur passent par ce client.

Pour le développement, ajoutez aussi (paiements simulés et Swagger) :

```properties
MOCK_PAYMENTS_ENABLED=true
SWAGGER_ENABLED=true
```

## Option A — Recommandée en développement : bases + Keycloak dans Docker, backend et frontend en local

```bash
# 1) Bases de données et Keycloak
docker compose up -d db keycloak-db keycloak

# 2) Attendre que Keycloak ait importé le realm (≈ 30 à 60 s) :
docker compose logs -f keycloak        # Ctrl+C quand « Running the server » apparaît

# 3) Backend (dans le dossier backend) — Java 25 et Maven requis
mvn spring-boot:run

# 4) Frontend (dans le dossier frontend) — Node 22
npm install
npm start
```

Le backend lit les variables d'environnement, pas le fichier `.env` : si vous le lancez depuis un terminal, exportez les
variables utiles (`KEYCLOAK_ADMIN_CLIENT_SECRET`, et `SPRING_DATASOURCE_*` si vous changez les valeurs par défaut),
ou renseignez-les dans la configuration de lancement de votre IDE.

⚠️ Ne copiez pas telle quelle la ligne `SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/…` de `.env.example` dans votre
terminal pour un backend lancé en local : le nom d'hôte `db` n'existe que dans le réseau Docker (utilisez `localhost`).

Les migrations de base de données s'appliquent automatiquement au démarrage du backend (Flyway).

## Option B — Tout dans Docker (backend + bases + Keycloak)

```bash
docker compose up --build
```

Le backend est construit à partir du `Dockerfile` (accès à Maven Central nécessaire). Le frontend se lance à part :
`npm start` pour le développement. L'image `frontend/Dockerfile` (Nginx) construit la version **production** : elle
utilise `environment.production.ts` (adresses `api.allodakar.sn` / `auth.allodakar.sn`) et ne convient donc pas telle
quelle en local.

## Avec la vérification du téléphone par SMS dans Keycloak (optionnel)

```bash
docker compose -f docker-compose.yml -f docker-compose.keycloak-sms.yml up --build
```

Puis suivre `KEYCLOAK-2FA.md` (configuration de la console Keycloak).

## Premier lancement : vérifications

1. http://localhost:8080 → console Keycloak → realm **allo-dakar** doit exister.
2. http://localhost:4200 → « Se connecter » → redirection vers Keycloak → compte démo
   `admin.demo@allodakar.sn` / `ChangeMe123!` (rôle ADMIN, à supprimer hors usage local).
3. http://localhost:8081/actuator/health → `{"status":"UP"}`.

## Commandes utiles

```bash
docker compose ps                  # état des conteneurs
docker compose logs -f backend     # journaux du backend (Option B)
docker compose down                # arrêter (les données sont conservées)
docker compose down -v             # arrêter ET effacer les bases (repart de zéro, realm réimporté)
```

## Si ça ne marche pas

| Symptôme | Cause probable | Solution |
|----------|----------------|----------|
| « Invalid redirect URI » à la connexion | Le realm existait déjà avec l'ancienne liste d'URL | Console Keycloak → Clients → `allo-dakar-frontend` → ajouter `http://localhost:4200/*` en *Valid redirect URIs*, ou `docker compose down -v` puis relancer |
| Toutes les requêtes API répondent 401 après connexion | Émetteur du jeton différent de celui attendu par le backend | Le « iss » du jeton doit être `http://localhost:8080/realms/allo-dakar` : vérifier `KEYCLOAK_ISSUER_URI` et `KC_HOSTNAME` |
| Suspension / rôles : « URI with undefined scheme » ou erreur 403 de Keycloak | Secret client absent ou différent, ou rôle manquant | `KEYCLOAK_ADMIN_CLIENT_SECRET` = secret du realm ; ajouter les rôles `manage-users` et `view-realm` au compte de service |
| Le backend ne démarre pas : connexion refusée à la base | Mot de passe ou utilisateur différents | Aligner `POSTGRES_*` (ou `SPRING_DATASOURCE_*`) |
| Le backend démarre avant Keycloak (Option B) | Keycloak importe encore le realm | Patienter, le backend retente ; sinon `docker compose restart backend` |
| Erreur `KEYCLOAK_ADMIN_PASSWORD is required` | Variable manquante dans `.env` | Renseigner `.env` (étape 0) |
