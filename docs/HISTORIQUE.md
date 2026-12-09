# Historique et décisions

Ce qu'un nouveau venu ne peut pas deviner en lisant le code.

## D'où vient l'app

- **Mars à novembre 2026** : app React Native (`react-native-tvos` + `react-native-video` patché), paquet `com.apptv`, dépôt `letvtor2k`, branche `main`.
- **Décembre 2026** : réécriture native dans ce code (paquet `com.letvtor`). Motif : tous les bugs sérieux se situaient à la frontière entre JavaScript et le lecteur natif, l'app ne visait qu'Android TV, et l'APK pesait 50 Mo sur une box presque pleine.

## Ce que l'enquête sur les gels a établi (été 2026)

- Le gel complet de la box vient du micrologiciel Amlogic (décodeur sécurisé et compositeur), pas de l'app ni de la mémoire.
- Déclencheurs observés : zapping rapide entre flux chiffré et clair, lecture DRM de plusieurs heures, reprises d'erreur en rafale.
- Parades retenues, toutes reprises ici : zapping temporisé, débit plafonné en DRM, démarrage à bas débit, reprises espacées et plafonnées, mode tunnel.
- Le plugin Kodi de référence plafonne lui aussi le contenu protégé à 480p.

## Bugs trouvés pendant la réécriture

| Symptôme | Cause | Correction |
|---|---|---|
| RMC/BFM : login redemandé puis 504 | RMC BFM Play remplacé par RMC+, ancien SSO abandonné | nouveau flux Cognito + BFF + DRMtoday |
| M6 : son sans image après un passage en arrière-plan | décodeur sécurisé détruit par la box, lecture reprise sans reconstruction | libération à `onStop`, relance à `onStart` |
| Retour ne ferme rien à la première pression | Compose retire d'abord le focus | `Modifier.onBack` |
| Widevine en échec sur un appareil neuf | provisioning envoyé en GET | POST |
| Public Sénat, T18, CNews, CStar en 403 | CDN Dailymotion refusant le client HTTP d'Android | flux via OkHttp |
| Novo 19 : son et image figée | rendu tunnel de la box sur ce flux | repli hors tunnel après 6 s |
| Erreur attribuée à la mauvaise chaîne | l'écran d'erreur restait pendant le zapping et ne nommait pas la chaîne | erreur effacée au zapping, nom affiché |
| Replay 6play peu pratique | l'API liste d'abord des dossiers de marques | liste de genres choisie (`SixPlay.FOLDERS`) |
| Catalogue Arte vide | ancien chemin d'API en 404 | `api.arte.tv/api/emac/v4/...` |

## État de validation (décembre 2026)

Vérifié sur l'émulateur : grille, directs sans compte, zapping, arrière-plan et reprise, Novo 19 en Widevine, replay france.tv et Arte en lecture, navigation des catalogues 6play, TF1+ et RMC+, recherche.

Vérifié sur la box : démarrage, directs France TV, Arte, L'Équipe, T18, repli tunnel de Novo 19. L'utilisateur a indiqué que « globalement tout marche », sans détailler les chaînes à compte.

Non vérifié : la tenue du mode tunnel sur M6 et les autres chaînes DRM, la stabilité sur plusieurs heures, l'avance accélérée à l'appui long, le défilement automatique des résumés longs.

## Pistes ouvertes

- Rendre le repli tunnel permanent par chaîne (aujourd'hui mémorisé le temps de la session, d'où 6 à 7 s d'attente sur Novo 19 à chaque lancement).
- Savoir si la box signale la première image en mode tunnel ; sinon revoir la détection.
- Recherche TF1+ distante (aujourd'hui limitée aux programmes chargés).
- Chaînes sur l'écran d'accueil Google TV et commande vocale : non faits.
- L'ancien écran noir au démarrage de l'app React Native n'a pas été observé sur la version native, mais n'a pas été testé par un redémarrage de la box.

## Choix d'interface

- Interface sobre et « pro » : fond neutre, pas de halo coloré.
- Vrais logos des services, chargés en ligne plutôt qu'embarqués.
- Le replay doit se parcourir tous fournisseurs confondus et se chercher avec des fautes de frappe.
- Les retours de test arrivent souvent en une phrase depuis la télévision : toujours recouper avec le journal de la box.
