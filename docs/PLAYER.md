# Lecteur

Deux classes : `PlayerEngine` parle à ExoPlayer, `PlaybackController` décide quoi lui demander. L'interface ne touche qu'au contrôleur.

## Pourquoi tant de précautions

La box cible (Xiaomi MiTV-AFKR0, Amlogic) a un décodeur vidéo sécurisé instable. Sollicité trop souvent ou trop fort en Widevine L1, il se bloque : image figée, puis toute la box, réseau compris, jusqu'au redémarrage. Le service fautif vit hors de l'app, donc la tuer ne suffit pas. Tout ce qui suit sert à ménager ce décodeur.

## `PlayerEngine`

- Un seul `ExoPlayer`, créé avec le `ViewModel` et libéré avec lui.
- Sources via `OkHttpDataSource` (obligatoire, voir `PROVIDERS.md`, Dailymotion).
- Type de flux déduit de l'URL (`player/Media.kt`) : `.mpd` ou `/dash` → DASH, `.mp4` → progressif, sinon HLS.
- Tampon : 5 s minimum, 30 s maximum, lecture dès 1,5 s. Débit initial estimé à 1,2 Mb/s pour que le premier segment ne soit pas en haute définition.
- Débit vidéo plafonné à 2,5 Mb/s pour un flux DRM, 6 Mb/s sinon.
- DRM : `DefaultDrmSessionManager` avec `DirectDrmCallback`.
- Sous-titres : désactivés par défaut. Chaque sous-titre est recentré en bas de l'écran, parce que les chaînes envoient des positions qui font sauter le texte.
- `MediaSession` : relaie les touches média de la télécommande.
- Erreur « en retard sur le direct » : retour au direct sans passer par les reprises.

### Licence Widevine (`DirectDrmCallback`)

- La requête de licence est un POST du challenge, avec les en-têtes du fournisseur. `Content-Type`, `Host` et `User-Agent` sont gérés à part.
- DRMtoday répond soit par la licence brute, soit par un JSON `{"license": "<base64>"}` : les deux sont acceptés.
- Le provisioning (appareil jamais provisionné) est un POST à corps vide vers `defaultUrl&signedRequest=...`.

### Surveillance

Une boucle toutes les 5 s :
- **Sortie de veille** : si deux tours sont séparés de plus de 90 s, la box dormait. Le contrôleur ferme la lecture et revient à la grille.
- **Image figée** : si le compteur d'images rendues ne bouge plus pendant deux tours alors que la lecture est en cours, `onVideoStall` est émis. Le compteur n'est cru qu'une fois vu en mouvement, et le contrôleur ignore ce signal en mode tunnel.

## `PlaybackController`

État exposé à Compose : liste des chaînes, index joué et index visé, chargement, erreur, pause, pistes, réglages.

| Mécanisme | Comportement | Constante |
|---|---|---|
| Zapping temporisé | le bandeau change tout de suite, le décodeur n'est reconstruit qu'une fois la chaîne choisie | 500 ms |
| Même chaîne | rouvrir la chaîne déjà à l'antenne ne relance rien | — |
| Reprises sur erreur | re-résolution puis relance, délais de 1,5 s, 3 s, 4,5 s | 3 essais |
| Remise à zéro des essais | seulement après une lecture stable | 20 s |
| Repli tunnel | flux DRM en mode tunnel ; sans image, relance sans tunnel pour cette chaîne | 6 s |
| Arrière-plan | décodeur libéré à `onStop`, flux re-résolu et relancé à `onStart` | — |
| Avance maintenue | le pas double tous les 4 crans : 10 s, 20 s, 40 s… | 600 s max |
| Validation du saut | le saut s'applique quand la touche est relâchée | 400 ms |

### Mode tunnel

En mode tunnel, la vidéo va directement au plan matériel sans passer par le compositeur Android. Sur l'ancienne app, cela avait supprimé le gel sur M6 en lecture longue. Mais sur certains flux le rendu tunnel de la box joue le son sur une image figée : c'est le cas de Novo 19. D'où le repli : si `onRenderedFirstFrame` n'arrive pas dans les 6 s suivant la fin du chargement, la chaîne est ajoutée à `noTunnel` (mémoire de la session) et relancée.

Point non éclairci : la box ne signale peut-être jamais la première image en mode tunnel, même quand la vidéo s'affiche. Dans ce cas toutes les chaînes DRM finissent hors tunnel après 6 s. Le journal le montre (`Image affichée : … (tunnel=true|false)`).

### Arrière-plan

Quand l'app perd le premier plan, la box détruit le décodeur vidéo sécurisé mais laisse repartir l'audio. Reprendre sans reconstruire donne « le son sans l'image ». Le contrôleur libère donc lui-même le décodeur et repart d'un flux neuf au retour, pour toutes les chaînes.

## Aperçu dans la grille

`GridScreen.ChannelPreview` crée un second `ExoPlayer` muet, limité à 480p, sur une `TextureView`, après 2,5 s de focus. Il n'est proposé que pour les chaînes sans DRM et quand aucune lecture ne tourne derrière la grille.
