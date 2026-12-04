# OBD+ — mises à jour et signature

OBD+ est un fork d'AndrOBD, sous sa licence d'origine. Le dépôt est public : aucun jeton GitHub personnel ne doit être intégré dans l'APK. Les releases sont lisibles sans authentification.

## Première configuration (une seule fois)

Créer une clé de signature permanente dédiée à OBD+, au format PKCS12, avec l'alias `obdplus`. Conserver hors Git une copie de la clé et de son mot de passe. Ne jamais déposer une clé, un token ou un mot de passe dans le dépôt, même dans une branche séparée.

Dans Settings > Secrets and variables > Actions, créer :
- `OBDPLUS_KEYSTORE_BASE64` : contenu de la clé PKCS12 encodé en Base64, sans saut de ligne.
- `OBDPLUS_SIGNING_PASSWORD` : mot de passe de la clé et du magasin.

Sur un ordinateur avec Java 17 et GitHub CLI authentifié, le script `scripts/setup-signing.sh` crée une nouvelle clé locale et configure les deux secrets. Il refuse d'écraser une clé locale existante. Ne pas le relancer pour remplacer une clé déjà utilisée en production. La clé doit être sauvegardée hors ligne avant publication.

## Compilation et publication

Dans Actions > OBD+ signed APK > Run workflow, laisser publish désactivé pour une compilation signée de validation sans release. Une fois les tests et la signature vérifiés, lancer avec publish activé pour publier. Le workflow publie uniquement depuis master dans le fork OBD+. La CI ordinaire ne publie pas d'APK.

Augmenter versionCode et versionName dans androbd/build.gradle à chaque nouvelle release. Ne jamais changer applicationId (fr.gitskrap.obdplus) ou la signature après la première installation. Le namespace Java historique est conservé. Ne jamais substituer une clé debug à la clé permanente.

Assets de chaque release vX.Y.Z : OBDPlus.apk, update.json (versionCode, versionName, apk, sha256), SHA256SUMS. Les versions existantes ne sont pas remplacées par le workflow.

## Sur le téléphone

Paramètres > Mise à jour de l’application : recherche de la dernière release stable, comparaison du versionCode, téléchargement en HTTPS, contrôle SHA-256, identité du package, version et certificat correspondant à celui de l'APK installé. En cas d'échec, aucune installation. Android demande la confirmation d'installation et éventuellement l'autorisation d'installer depuis cette application. Aucune mise à jour silencieuse. Les données restent en place lors d'une mise à jour normale.

## Validation avant la première publication

- Compilation, tests unitaires et lint réussis.
- Installer une APK de validation signée avec la clé permanente ; construire une seconde version de validation et vérifier la mise à jour sans perte de données avant de généraliser la publication.
- Vérifier les cas sans réseau, sans release, métadonnées invalides, mauvais SHA-256, mauvaise signature, version identique ou inférieure et refus de l'autorisation Android.
- Vérifier les permissions Bluetooth, la simulation et les plugins après le changement d'applicationId. Le véhicule réel et le comportement de la connexion en arrière-plan nécessitent des tests matériels.
- Le dépôt public et les releases ne doivent contenir aucune donnée personnelle de conduite ni de diagnostic.

État initial : code intégré, compilation et installation réelle non encore validées ; aucune APK publiée par cette modification.
