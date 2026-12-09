# Architecture

## Vue d'ensemble

```
MainActivity ── setContent { App(viewModel) }
     │  onStart / onStop ──────────────► PlaybackController.onForeground / onBackground
     ▼
AppViewModel (AndroidViewModel)
  ├─ Store            identifiants et préférences (SharedPreferences "letv_storage")
  ├─ Catalog          sessions + résolution des chaînes et des replays
  │    └─ providers/* FranceTv, Arte, Dailymotion, Novo19, SixPlay, Tf1, RmcPlus
  ├─ PlayerEngine     ExoPlayer unique pour toute la vie du processus
  └─ PlaybackController  logique de lecture, exposée en état Compose
```

Une seule activité, un seul `ViewModel`, pas de bibliothèque de navigation ni d'injection de dépendances. L'app fait environ 4 900 lignes de Kotlin.

## Dépendances

Kotlin 2.1.20, AGP 8.12, Gradle 9.0, `compileSdk` 35, `minSdk` 24, `targetSdk` 34.

| Bibliothèque | Usage |
|---|---|
| Compose (BOM 2025.04.01) `ui`, `foundation`, `material3` | interface ; `material3` ne sert qu'à l'indicateur de chargement |
| Media3 1.8.0 `exoplayer`, `dash`, `hls`, `ui`, `session`, `datasource-okhttp` | lecture, sous-titres, session média |
| OkHttp 4.12 | toutes les requêtes, y compris les flux |
| Coil 2.7 | images |
| `org.json` (plateforme) | JSON, sans génération de code |

Le build release active R8 (`isMinifyEnabled`, `isShrinkResources`) : l'APK pèse environ 2,6 Mo. Il est signé avec la clé décrite dans `keystore.properties` (non versionné, voir `keystore.properties.example`), sinon avec la clé de debug standard d'Android. Garder toujours la même clé : un APK signé autrement ne s'installe pas par-dessus et oblige à désinstaller, ce qui efface les identifiants.

## Modèle (`model/Models.kt`)

- `Channel` : une chaîne affichable. `provider` + `providerRef` disent comment la re-résoudre ; `url` et `drm` sont le résultat de la dernière résolution ; `locked` signifie « compte requis ».
- `Stream` : résultat d'une résolution (`url`, `drm`, titre et image du programme).
- `Drm` : serveur de licence Widevine + en-têtes à envoyer.
- `Service` : les trois services à compte (`SIXPLAY`, `TF1`, `RMC`), avec leur clé de stockage.
- `ReplayItem` : un programme (`PROGRAM`, ouvre une fiche) ou une vidéo (`EPISODE`, se lit). `refId` est l'identifiant propre au fournisseur (un identifiant, un slug, ou un chemin d'API pour RMC+).
- `ReplayGroup` : les cinq catalogues replay.

## Cycle de vie d'une chaîne

1. **Démarrage** (`AppViewModel.init` → `Catalog.loadAll`) : les chaînes libres et les trois services sont résolus en parallèle. Un service dont le login échoue fournit ses chaînes en version verrouillée. Le tout est trié par numéro TNT.
2. **Ouverture** (`openChannel`) : la chaîne est re-résolue (`Catalog.refreshChannel`) pour obtenir une URL et un jeton frais, puis passée à `PlaybackController.open` avec la liste des chaînes lisibles.
3. **Zapping** : `PlaybackController.zap` re-résout la chaîne cible au moment où le zapping se stabilise.
4. **Retour sur la grille** : la lecture continue derrière la grille assombrie. Quitter vers les réglages ou le replay ferme la lecture.
5. **Arrière-plan** : `onStop` libère le décodeur, `onStart` re-résout et relance.

## Reconnexion (`Catalog.withRelogin`)

Les jetons des fournisseurs expirent en une heure environ. Toute résolution d'une chaîne à compte passe par `withRelogin` : en cas d'échec, l'app se reconnecte avec les identifiants enregistrés et réessaie une fois. Pour RMC+, une réponse sans bloc `video` vaut refus du jeton et lève `AuthRequiredException`.

Quand aucun identifiant n'est enregistré, `AuthRequiredException` remonte jusqu'au `ViewModel`, qui ouvre le dialogue de connexion puis rejoue l'action (`afterLogin`).

## Journal

`dbg("...")` écrit dans logcat (tag `leTVtor`) et dans un tampon de 200 lignes affiché par l'écran Réglages → Logs. Les lignes contenant `ERREUR` y sont en rouge.
