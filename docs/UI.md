# Interface

Tout est en Compose, sans thème Material : couleurs et tailles viennent de `Palette` et des composants de `ui/Components.kt`. L'écran fait 960 × 540 dp sur la box.

## Navigation

`AppViewModel.screen` (énumération `Screen`) décide de ce que `ui/App.kt` affiche. Pas de pile générique : chaque écran sait où il revient.

```
SPLASH → GRID ⇄ PLAYER
          ├→ SETTINGS → LOGS
          └→ REPLAY_HUB (accueil replay + recherche)
                ├→ REPLAY_LIST (catalogue d'un fournisseur) → REPLAY_EPISODES → PLAYER
                └→ REPLAY_EPISODES → PLAYER
```

- `playerOrigin` : écran vers lequel le lecteur revient.
- `replayStack` : fiches programme empilées (RMC+ a des pages imbriquées). `replayRoot` : écran d'où l'on est entré dans la première fiche.
- `replayFocus` : dernier élément choisi par écran, pour remettre le focus dessus au retour.
- La surface vidéo (`PlayerSurface`) reste montée tant qu'une lecture existe ; la grille se dessine par-dessus avec un voile sombre. Sans lecture, c'est `AppBackground` qui sert de fond.

## Télécommande et focus

- `Focusable` (Components) : rend un élément sélectionnable, gère l'agrandissement animé et prévient au focus. À utiliser pour tout élément cliquable.
- `RequestFocus(requester, clé)` : donne le focus initial d'un écran.
- **Touche Retour** : `Modifier.onBack { }`. Compose utilise la première pression sur Retour pour retirer le focus, donc un `BackHandler` seul demande deux pressions. `onBack` intercepte la touche et garde un `BackHandler` en secours.
- Champs de texte : `Field` (Dialogs) rend haut et bas à la navigation, sinon le focus reste piégé dans le champ. Valider ferme le clavier.
- Grille : maintenir Retour 1 s affiche « Maintenez pour quitter », 3 s quitte. Un appui court revient à la lecture en cours.

## Lecteur (`ui/PlayerScreen.kt`)

Trois états d'habillage : rien, barre de progression seule, contrôles complets.

| Touche | Sans habillage | Barre seule | Contrôles |
|---|---|---|---|
| Gauche / droite | zapper (ou avancer si une seule vidéo) | avancer / reculer | naviguer entre boutons |
| Bas | afficher la barre | — | — |
| Haut | — | masquer | aller sur la barre |
| OK | afficher les contrôles | afficher les contrôles | activer le bouton |
| OK sur une erreur | réessayer | | |
| Chaîne + / − | zapper | zapper | — |
| Lecture / pause | basculer | basculer | basculer |

La barre masque après 5 s, les contrôles après 60 s sans touche. En direct, la barre affiche « DIRECT » et le retard sur le direct au lieu des durées. Les menus (langue, sous-titres, qualité, taille) sont des `OptionsDialog`.

## Replay (`ui/ReplayScreens.kt`)

- **Accueil** (`ReplayHubScreen`) : champ de recherche, tuiles des fournisseurs avec leurs logos, puis les rayons des cinq catalogues entrelacés (`AppViewModel.replayHomeRows`, six rayons par fournisseur).
- **Recherche** : dès deux lettres. Résultats locaux immédiats (`FuzzySearch`), puis résultats des moteurs de 6play, france.tv, RMC+ et Arte après 450 ms. Classement par proximité du titre avec la saisie.
- **Catalogue** (`ReplayListScreen`) : bandeau du programme survolé (image fondue par `fadeEdges`), puis les rayons.
- **Fiche programme** (`ReplayEpisodesScreen`) : à gauche le titre et le résumé complet de l'épisode survolé (défilement automatique s'il dépasse), à droite les onglets de saisons et la liste des épisodes.

## Apparence

- Fond : anthracite avec deux halos très légers (`AppBackground`). L'utilisateur a refusé un fond coloré saturé et un halo rouge autour des cartes : rester sobre.
- Carte sélectionnée : contour blanc, léger agrandissement, ombre neutre.
- Logos des fournisseurs : chargés depuis Wikimedia Commons (`ProviderLogo` dans `ReplayScreens.kt`), mis en cache par Coil ; sans réseau, le nom du service s'affiche à la place. Aucun logo tiers n'est versionné.
