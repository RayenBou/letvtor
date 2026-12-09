# leTVtor

Application Android TV pour regarder les chaînes de la TNT française en direct et en replay, depuis une seule grille pilotée à la télécommande.
Écrite en Kotlin avec Jetpack Compose et Media3.

> **Projet personnel et non officiel.** leTVtor n'est affilié à aucune chaîne ni plateforme (France Télévisions, Arte, M6 / M6+, TF1 / TF1+, RMC / RMC+, Dailymotion, Novo 19). Il n'héberge, ne rediffuse et ne déchiffre lui-même aucun contenu : il lit les flux publiés par les services officiels, avec le lecteur et le module DRM d'Android. Les chaînes à compte demandent **vos propres identifiants**, qui restent sur l'appareil. Les noms et logos cités appartiennent à leurs propriétaires respectifs ; les logos sont chargés depuis Wikimedia Commons et ne sont pas distribués avec le code. Usage personnel, en France, dans le respect des conditions d'utilisation de chaque service.

## Contenu

| Groupe | Chaînes | Accès |
|---|---|---|
| France TV | France 2, 3, 4, 5, France Info, LCP | libre |
| Arte, Novo 19 | Arte, Novo 19 | libre |
| Dailymotion | Public Sénat, CNews, CStar, T18, L'Équipe | libre |
| M6+ | M6, W9, 6ter, Gulli | compte M6+ |
| TF1+ | TF1, TMC, TFX, LCI, TF1 Séries Films | compte TF1+ |
| RMC+ | BFM TV, RMC Story, RMC Découverte, RMC Life | compte RMC+ |

Replay : france.tv, M6+, TF1+, RMC+ et Arte, avec une page commune et une recherche tolérante aux fautes de frappe.

Les API des services ne sont pas documentées publiquement et changent sans prévenir : une chaîne peut cesser de fonctionner du jour au lendemain. `docs/PROVIDERS.md` décrit chaque intégration et les pièges connus.

## Installer

Pas de distribution sur le Play Store. Construire l'APK (voir ci-dessous) puis l'installer sur la box Android TV avec `adb` :

```bash
adb connect <ip-de-la-box>:5555
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Construire

Prérequis : JDK 17 et le SDK Android (plateforme 35), déclaré dans `local.properties` (`sdk.dir=...`).

```bash
./build.sh release patch          # APK release, version +0.0.1
./build.sh release none install   # sans changer la version, puis installe sur la box (TV_DEVICE=ip:port)
./gradlew :app:testDebugUnitTest              # tests hors ligne
./gradlew :app:testDebugUnitTest -Plive=true  # + appels réels aux API des fournisseurs
```

Pour signer avec votre propre clé, copier `keystore.properties.example` en `keystore.properties`. Sans ce fichier, la clé de debug standard d'Android est utilisée. Gardez toujours la même clé : changer de clé oblige à désinstaller l'app, ce qui efface les identifiants enregistrés.

## Documentation

| Fichier | Sujet |
|---|---|
| `CLAUDE.md` | l'essentiel pour reprendre le projet : commandes, carte du code, règles à ne pas casser |
| `docs/ARCHITECTURE.md` | structure, modèle, cycle de vie d'une chaîne, reconnexion |
| `docs/PROVIDERS.md` | API de chaque fournisseur : login, direct, replay, recherche, pièges |
| `docs/PLAYER.md` | lecteur Media3, DRM, mode tunnel, protections pour les box Amlogic |
| `docs/UI.md` | navigation, télécommande, écrans |
| `docs/DEV.md` | build, tests, box, émulateur |
| `docs/HISTORIQUE.md` | origine du projet, bugs rencontrés, ce qui est vérifié ou non |

## Remerciements

Les intégrations ont été recoupées avec le plugin Kodi [Catch-up TV & More](https://github.com/Catch-up-TV-and-More/plugin.video.catchuptvandmore).

## Licence

[GPL-3.0](LICENSE).
