# leTVtor

[English](README.md) · **Français**

Une application Android TV pour regarder les chaînes de la TNT française en direct et en replay, depuis une seule grille pilotée à la télécommande.

- **Direct :** 26 chaînes de la TNT sur un seul écran, avec le programme en cours de chacune.
- **Replay :** france.tv, M6+, TF1+, RMC+ et Arte au même endroit, avec une recherche qui tolère les fautes de frappe.
- **Léger :** environ 3 Mo, pensé pour les box Android TV modestes (testé sur une Xiaomi Mi Box).

> **Projet personnel et non officiel.** leTVtor n'est affilié à aucune chaîne ni plateforme (France Télévisions, Arte, M6 / M6+, TF1 / TF1+, RMC / RMC+, Dailymotion, Novo 19). Il n'héberge, ne rediffuse et ne déchiffre lui-même aucun contenu : il lit les flux publiés par les services officiels, avec le lecteur et le module DRM d'Android. Les chaînes à compte utilisent **vos propres identifiants**, qui restent sur l'appareil. Les noms et logos appartiennent à leurs propriétaires ; les logos sont chargés depuis Wikimedia Commons et ne sont pas distribués avec le code. Usage personnel, en France, dans le respect des conditions d'utilisation de chaque service.

## Chaînes

| Groupe | Chaînes | Accès |
|---|---|---|
| France TV | France 2, 3, 4, 5, France Info, LCP | libre |
| Arte, Novo 19 | Arte, Novo 19 | libre |
| Dailymotion | Public Sénat, CNews, CStar, T18, L'Équipe | libre |
| M6+ | M6, W9, 6ter, Gulli | compte M6+ |
| TF1+ | TF1, TMC, TFX, LCI, TF1 Séries Films | compte TF1+ |
| RMC+ | BFM TV, RMC Story, RMC Découverte, RMC Life | compte RMC+ |

Les chaînes limitent leurs flux à la France : il faut une connexion internet française.

---

## Installer

Il vous faut :

- un appareil **Android TV / Google TV** sous Android 7 ou plus récent (Mi Box, Chromecast avec Google TV, Nvidia Shield, téléviseur avec Android TV intégré…) ;
- l'**APK** de la [page Releases](https://github.com/RayenBou/letvtor/releases/latest) (`letvtor-x.y.z.apk`).

L'app n'est pas sur le Play Store. Choisissez **une** des deux méthodes ci-dessous.

### Méthode A : depuis la télé, avec l'app Downloader (sans ordinateur)

1. Sur la télé, ouvrez le **Play Store**, cherchez **Downloader** (de AFTVnews) et installez-la.
2. Autorisez-la à installer des apps : **Paramètres → Applications → Sécurité et restrictions → Sources inconnues**, activez **Downloader**.
   (Sur Google TV : **Paramètres → Système → À propos**, cliquez 7 fois sur **Build de l'OS Android TV** pour débloquer le mode développeur, puis **Paramètres → Applications → Sécurité et restrictions → Sources inconnues**.)
3. Ouvrez **Downloader** et tapez l'adresse de l'APK indiquée sur la page Releases, par exemple :
   `https://github.com/RayenBou/letvtor/releases/download/v1.4.1/letvtor-1.4.1.apk`
4. À la fin du téléchargement, choisissez **Installer**, puis **Ouvrir**.

### Méthode B : depuis un ordinateur, avec adb

1. **Activez le mode développeur sur la télé :** **Paramètres → Système (ou Préférences de l'appareil) → À propos**, cliquez 7 fois sur **Build** (ou **Build de l'OS Android TV**).
2. **Activez le débogage :** **Paramètres → Système → Options pour les développeurs**, activez **Débogage USB** (et **Débogage réseau** s'il apparaît).
3. **Notez l'adresse IP de la télé :** **Paramètres → Réseau et Internet →** votre réseau. Par exemple `192.168.1.20`.
4. **Installez adb sur l'ordinateur :**
   - Windows / macOS / Linux : téléchargez les [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) et dézippez-les ;
   - ou : `brew install android-platform-tools` (macOS), `sudo apt install adb` (Debian/Ubuntu).
5. **Connectez-vous et installez** (dans un terminal, depuis le dossier qui contient l'APK) :
   ```bash
   adb connect 192.168.1.20:5555
   adb install -r letvtor-1.4.1.apk
   ```
   La première fois, la télé demande **« Autoriser le débogage USB ? »** : cochez **Toujours autoriser depuis cet ordinateur** et validez, puis relancez `adb connect`.

### Premier lancement

1. Ouvrez **leTVtor** depuis la liste des apps de la télé.
2. Les chaînes libres se lancent tout de suite. Les chaînes avec un cadenas demandent un compte : sélectionnez-en une, ou allez dans **⚙ Paramètres → Comptes**, et connectez-vous avec votre compte **M6+**, **TF1+** ou **RMC+**.
3. Les identifiants restent uniquement sur la télé. **Paramètres → Réinitialiser les identifiants** les efface.

### Mettre à jour

Téléchargez le nouvel APK et installez-le de la même façon : réglages et comptes sont conservés. Avec adb : `adb install -r letvtor-x.y.z.apk`.

---

## Utilisation

| Où | Touche | Action |
|---|---|---|
| Grille | flèches, OK | choisir une chaîne, la regarder |
| Grille | Retour | revenir à la chaîne qui tourne derrière la grille |
| Grille | Retour maintenu 3 s | quitter l'app |
| Lecteur | gauche / droite, Chaîne + / − | changer de chaîne |
| Lecteur | bas | afficher la barre de progression (gauche / droite pour avancer en replay) |
| Lecteur | OK | afficher les contrôles : langue, sous-titres, qualité, taille de l'image |
| Lecteur | Retour | revenir à la grille ; la lecture continue derrière |
| Écran d'erreur | OK | réessayer |

- **Replay** (en haut à droite de la grille) : tous les catalogues sur une page, un champ de recherche tolérant aux fautes, puis programmes, saisons et épisodes.
- **⚙ Paramètres :** comptes, **Masquer chaînes d'info**, **Logs** (le journal de l'app, utile quand quelque chose ne marche pas).

## Dépannage

| Problème | Que faire |
|---|---|
| `adb` affiche `unauthorized` | Acceptez la demande de débogage sur la télé, puis relancez `adb connect`. |
| `INSTALL_FAILED_INSUFFICIENT_STORAGE` | Libérez de la place : `adb shell pm trim-caches 1000M`, puis réinstallez. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | La version installée est signée avec une autre clé : désinstallez-la d'abord (les comptes seront perdus). |
| Une chaîne affiche « Impossible de lire… » | Appuyez sur OK pour réessayer. Si ça persiste, ouvrez **Paramètres → Logs** : les chaînes changent leurs API sans prévenir, [ouvrez une issue](https://github.com/RayenBou/letvtor/issues) avec les lignes du journal. |
| Cadenas sur une chaîne alors que vous avez un compte | Reconnectez-vous depuis **Paramètres → Comptes**. |
| Pas de logos sur la page Replay | Ils se chargent depuis internet ; le nom du service s'affiche en attendant. |

---

## Compiler soi-même

Prérequis : JDK 17 et le SDK Android (plateforme 35). Indiquez le SDK dans `local.properties` :

```properties
sdk.dir=/chemin/vers/android-sdk
```

```bash
./gradlew :app:assembleRelease                 # APK dans app/build/outputs/apk/release/
./build.sh release patch                       # idem, et version +0.0.1
TV_DEVICE=192.168.1.20:5555 ./build.sh release none install   # compile, installe et lance sur la télé
./gradlew :app:testDebugUnitTest               # tests hors ligne
./gradlew :app:testDebugUnitTest -Plive=true   # + appels réels aux API des fournisseurs
```

Pour signer avec votre propre clé, copiez `keystore.properties.example` en `keystore.properties` et remplissez-le. Sans ce fichier, la clé de debug standard d'Android est utilisée. Gardez toujours la même clé : un APK signé avec une autre clé ne s'installe pas par-dessus l'existant.

### Documentation technique

| Fichier | Sujet |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | l'essentiel : commandes, carte du code, règles à ne pas casser |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | structure, modèle, cycle de vie d'une chaîne, reconnexion |
| [`docs/PROVIDERS.md`](docs/PROVIDERS.md) | API de chaque fournisseur : login, direct, replay, recherche, pièges |
| [`docs/PLAYER.md`](docs/PLAYER.md) | lecteur Media3, DRM, mode tunnel, protections pour les box Amlogic |
| [`docs/UI.md`](docs/UI.md) | navigation, télécommande, écrans |
| [`docs/DEV.md`](docs/DEV.md) | build, tests, box, émulateur |
| [`docs/HISTORIQUE.md`](docs/HISTORIQUE.md) | origine du projet, bugs rencontrés, ce qui est vérifié ou non |

## Remerciements

Les intégrations ont été recoupées avec le plugin Kodi [Catch-up TV & More](https://github.com/Catch-up-TV-and-More/plugin.video.catchuptvandmore).

## Licence

[GPL-3.0](LICENSE)
