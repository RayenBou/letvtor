# Développer, tester, déployer

## Environnement

- JDK 17, SDK Android (plateforme 35, build-tools 35.0.0). `local.properties` contient `sdk.dir=<chemin du SDK>` et n'est pas versionné.
- Signature release : copier `keystore.properties.example` en `keystore.properties` et le faire pointer vers sa clé. Sans ce fichier, la clé de debug standard est utilisée.
- `adb` : `$ANDROID_HOME/platform-tools/adb`.

## Construire

`./build.sh [debug|release] [major|minor|patch|none] [install]`

- La version vit dans `gradle.properties` (`appVersion`). `versionCode` en est dérivé.
- `install` connecte la box (`TV_DEVICE`, par défaut `192.168.1.7:5555`), installe et lance l'app.
- Le build release est minifié par R8. Si une classe disparaît à tort, ajouter une règle dans `app/proguard-rules.pro`.

## Tests

| Fichier | Contenu | Réseau |
|---|---|---|
| `ParsersTest` | parseurs des fournisseurs, sur des JSON réduits et deux réponses RMC+ réelles (`src/test/resources`) | non |
| `FuzzySearchTest` | tolérance aux fautes et classement | non |
| `LiveProvidersTest` | vrais appels : directs et replays sans compte, catalogues, recherche 6play | oui, avec `-Plive=true` |

Les tests live sont ignorés sans `-Plive=true`. Ils échouent quand un fournisseur change son API : c'est leur rôle. Rien ne teste les logins ni les flux à compte.

## Sur la box

```bash
adb connect 192.168.1.7:5555
adb -s 192.168.1.7:5555 logcat -s leTVtor          # journal de l'app
adb -s 192.168.1.7:5555 logcat -d | grep -iE "ExoPlayerImplInternal|AmlogicVideoDecoder|tunnel"
adb -s 192.168.1.7:5555 exec-out screencap -p > capture.png
adb -s 192.168.1.7:5555 shell input keyevent DPAD_RIGHT   # piloter à distance
```

- `unauthorized` : la box attend que l'utilisateur accepte le débogage à l'écran. Relancer `adb connect` réaffiche la demande.
- `INSTALL_FAILED_INSUFFICIENT_STORAGE` : `adb shell pm trim-caches 1000M` puis réinstaller.
- La box quitte parfois le réseau (veille). Ne pas boucler indéfiniment sur `adb connect`.
- L'APK release n'est pas débogable : `run-as` ne fonctionne pas, les `SharedPreferences` ne sont pas lisibles de l'extérieur.
- Une autre app vidéo laissée en arrière-plan peut tenir la sortie audio et provoquer `AUDIO_TRACK_INIT_FAILED`.
- Lire le journal avant de conclure : l'utilisateur a déjà attribué à une chaîne l'erreur de sa voisine.

## Émulateur Google TV

```bash
$ANDROID_HOME/emulator/emulator \
  -avd GoogleTV -no-snapshot -no-boot-anim -no-window -no-audio -gpu swiftshader_indirect &
adb -s emulator-5554 shell getprop sys.boot_completed     # attendre 1
adb -s emulator-5554 install -r app/build/outputs/apk/release/app-release.apk
adb -s emulator-5554 shell am start -n com.letvtor/.MainActivity
adb -s emulator-5554 emu kill
```

- Toujours `-no-snapshot` : un instantané ramène l'horloge à sa date de création et casse TLS.
- L'émulateur sait lire du Widevine (Novo 19), ce qui valide la chaîne DRM de bout en bout.
- Il ne reproduit pas le décodeur Amlogic : gels, mode tunnel et comportements d'arrière-plan ne se vérifient que sur la box.
- Navigation scriptée : `input keyevent` avec ~0,8 s entre deux touches, puis `screencap`. Depuis la première carte de la grille : `DPAD_UP`, cinq `DPAD_RIGHT`, `DPAD_LEFT`, `DPAD_CENTER` ouvre le replay.
- Le clavier Google de l'émulateur plante parfois sur des touches injectées ; ce n'est pas l'app.

## Sonder une API de fournisseur

- Préférer un petit script Python ou un test JVM à des essais dans l'app.
- Dailymotion refuse curl et Python (403) mais accepte OkHttp : pour ce CDN, tester avec `LiveProvidersTest`.
- Ne jamais envoyer d'identifiants inventés en série à une API de login.
