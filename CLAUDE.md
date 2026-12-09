# leTVtor — guide pour Claude

Application **Android TV native** (Kotlin, Jetpack Compose, Media3) qui regroupe les chaînes de la TNT française en direct et leurs replays. Elle tourne sur une Xiaomi Mi Box (Amlogic, Android 11, 2 Go de RAM) pilotée à la télécommande. C'est la réécriture de l'ancienne app React Native `app-tv` (`com.apptv`), qui reste installable à côté.

L'utilisateur écrit en français, familièrement. Réponds en français.

## Commandes

```bash
./build.sh release patch            # APK release, version +0.0.1 (minor / major / none aussi)
./build.sh release none install     # sans bump, puis installe et lance sur la box
./gradlew :app:testDebugUnitTest              # tests hors ligne (parseurs, recherche)
./gradlew :app:testDebugUnitTest -Plive=true  # + appels réels aux API des fournisseurs
./gradlew :app:compileDebugKotlin -q          # vérification rapide de compilation
```

- SDK : chemin déclaré dans `local.properties` (`sdk.dir=...`, non versionné).
- Signature release : `keystore.properties` (non versionné, modèle dans `keystore.properties.example`). Ne jamais versionner de keystore.
- Box : `adb connect $TV_DEVICE` (par défaut `192.168.1.7:5555`) ; journal de l'app : `adb logcat -s leTVtor`.
- Émulateur Google TV : voir `docs/DEV.md`.

## Carte du code (`app/src/main/java/com/letvtor/`)

| Dossier | Rôle |
|---|---|
| `core/` | `Http` (OkHttp), helpers JSON `org.json`, `Dbg` (journal), `Store` (identifiants), `FuzzySearch` |
| `model/` | `Channel`, `Stream`, `Drm`, `Service`, `ReplayItem`, `ReplayGroup` |
| `providers/` | un `object` par fournisseur : login, direct, replay, recherche |
| `data/Catalog.kt` | sessions des 3 services, résolution des chaînes, reconnexion automatique |
| `player/` | `PlayerEngine` (ExoPlayer), `PlaybackController` (zapping, reprises, replis), licence Widevine |
| `ui/` | écrans Compose ; `AppViewModel.kt` (racine) porte la navigation et l'état |

Détails : `docs/ARCHITECTURE.md`, `docs/PROVIDERS.md`, `docs/PLAYER.md`, `docs/UI.md`, `docs/DEV.md`, `docs/HISTORIQUE.md`.

## Règles à ne pas casser

1. **Les flux passent par OkHttp** (`player/Media.kt`). Le client HTTP par défaut d'Android reçoit un 403 de Dailymotion.
2. **Touche Retour** : utiliser `Modifier.onBack { }` (`ui/Components.kt`), jamais `BackHandler` seul. Compose consomme la première pression pour retirer le focus.
3. **Un seul décodeur sécurisé à la fois.** Pas d'aperçu vidéo pour une chaîne DRM, zapping temporisé, reprises espacées. Le décodeur Amlogic de la box se bloque (gel complet, redémarrage nécessaire) quand on le sollicite trop.
4. **Mode tunnel avec repli** : les flux DRM démarrent en mode tunnel ; sans image après 6 s, la chaîne repart sans tunnel (`PlaybackController.watchTunnel`). Ne pas retirer ce repli : Novo 19 en dépend.
5. **Provisioning Widevine en POST** (`DirectDrmCallback`). En GET, Google répond 404.
6. **Jamais d'identifiants dans les logs ni dans le code.** Les comptes de l'utilisateur vivent dans les `SharedPreferences` de l'app.
7. **Ne pas marteler les API de login** des fournisseurs avec des identifiants de test.

## Conventions de code

- Pas de blocs de commentaires. Au plus une ligne, seulement pour un « pourquoi » non évident (contrainte matérielle, contournement).
- Parseurs JSON en fonctions `internal` pures, testées dans `ParsersTest`.
- Erreurs d'un fournisseur : journalisées par `dbg(...)`, jamais propagées jusqu'à faire tomber les autres (`Catalog.attempt`).
- Textes d'interface en français.
- Commits et push seulement quand l'utilisateur le demande.

## Vérifier un changement

1. `./gradlew :app:testDebugUnitTest -Plive=true`
2. Émulateur Google TV pour l'interface et les flux sans compte (France TV, Arte, Novo 19 en Widevine).
3. Box pour tout ce qui touche au lecteur ou aux chaînes à compte : seul l'utilisateur a les identifiants 6play, TF1+ et RMC+. Le lui demander plutôt que de supposer.

Une capture d'écran d'un flux protégé sort noire, et en mode tunnel la box ne signale pas les images affichées : sur une chaîne DRM, seul l'utilisateur peut confirmer qu'il y a de l'image.
