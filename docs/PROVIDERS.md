# Fournisseurs

Chaque fournisseur est un `object` dans `providers/`. Aucune de ces API n'est documentée publiquement : elles ont été relevées sur les sites officiels et recoupées avec le plugin Kodi [Catch-up-TV-and-More](https://github.com/Catch-up-TV-and-More/plugin.video.catchuptvandmore) (branche `dev`, `resources/lib/channels/fr/`), qui reste la meilleure référence quand un fournisseur change quelque chose.

Toutes les requêtes partent avec un `User-Agent` de navigateur de bureau (`core/Http.kt`).

| Fournisseur | Chaînes | Compte | Flux | DRM |
|---|---|---|---|---|
| France TV | France 2, 3, 4, 5, France Info, LCP | non | DASH | non |
| Arte | Arte | non | HLS | non |
| Dailymotion | Public Sénat, CNews, CStar, T18, L'Équipe | non | HLS | non |
| Novo 19 | Novo 19 | non (jeton anonyme) | DASH | Widevine |
| 6play | M6, W9, 6ter, Gulli | oui | HLS clair ou DASH | Widevine (DRMtoday) |
| TF1+ | TF1, TMC, TFX, LCI, TF1 Séries Films | oui | HLS | Widevine selon le flux |
| RMC+ | BFM TV, RMC Story, RMC Découverte, RMC Life | oui | HLS | Widevine (DRMtoday), sauf BFM TV |

## France TV (`FranceTv.kt`)

- Programme en cours : `api-mobile.yatta.francetv.fr/apps/channels/{slug}?platform=apps`, collection de type `live`.
- Flux : `k7.ftven.fr/videos/{id}?country_code=FR&capabilities=drm&os=androidtv&...`. La réponse donne une URL et une URL de jeton Akamai ; il faut appeler la seconde avec `url=` pour obtenir l'URL signée.
- Les identifiants de direct sont codés en dur (`CHANNELS`). Le `si_id` renvoyé par l'API des chaînes désigne un replay, pas le direct.
- Les URL signées expirent : les requêtes ajoutent `_={timestamp}` et des en-têtes `no-cache`, sinon un CDN peut resservir une URL périmée.
- Replay : les mêmes collections par chaîne, hors type `live` ; la vidéo se résout avec le même appel `k7`.
- Recherche : `apps/search?term=`. Seules les vidéos (avec `si_id`) sont gardées, pas les fiches programme.

## Arte (`Arte.kt`)

- Direct : URL HLS fixe ; le programme en cours vient de `api.arte.tv/api/player/v2/config/fr/LIVE`.
- Replay : `api.arte.tv/api/emac/v4/fr/web/pages/HOME` (zones → `content.data`). L'ancien chemin `www.arte.tv/api/rproxy/...` répond 404.
- Lecture : `player/v2/config/fr/{programId}`. Utiliser `programId`, pas `clip.id` (qui pointe sur une bande-annonce).
- Recherche : `pages/SEARCH?query=`.

## Dailymotion (`Dailymotion.kt`)

- `dailymotion.com/player/metadata/video/{id}` → `qualities.auto[0].url`.
- Public Sénat et T18 sont restreints à leur site : il faut `?embedder=` et l'en-tête `Referer` du site de la chaîne.
- Le CDN (`cdndirector.dailymotion.com`) filtre selon le client HTTP : OkHttp passe, `HttpURLConnection`, curl et Python reçoivent 403. Les tests manuels en curl sont donc trompeurs.

## Novo 19 (`Novo19.kt`)

API Red Bee (`exposure.api.redbee.live/.../OuestFrance/businessunit/novoplus`) : jeton anonyme (`auth/anonymous`), puis `entitlement/{asset}/play`. On préfère le format DASH avec Widevine. Le guide des programmes vient de `epg/{asset}/date/{jour}`.

## 6play / M6+ (`SixPlay.kt`)

- Login en trois temps : clé d'API Gigya lue dans le bundle JS du site (avec une clé de secours), `login-gigya.m6.fr/accounts.login`, puis `front-auth.6cloud.fr/.../getJwt` avec la signature Gigya.
- Le JWT doit porter un profil : après le premier `getJwt`, l'app lit `6play-users.6play.fr/v2/.../users/{uid}/profiles` et redemande un JWT avec `X-Auth-profile-id`. Sans profil, l'API layout renvoie la page « Choisissez votre profil ».
- Direct : depuis décembre 2026, le routeur de flux (`sr-m6web.live.6cloud.fr`) répond 498 `token:frontauth:missing` sans le paramètre `srtoken`. L'URL signée vient de l'API layout : `layout.6cloud.fr/front/v1/m6web/m6group_web/main/token-web-32/live/{m6|w9|6ter|gulli}/layout?nbPages=2&blockPage=1` (Bearer JWT), asset `format=dashcenc` contenant `srtoken=`. Titre et image du programme viennent toujours de `android.middleware.6play.fr/.../live?channel={code}`, dont l'URL sert de repli.
- Jeton DRM : `drm.6cloud.fr/.../users/{uid}/live/dashcenc_{code}/upfront-token`, envoyé à `lic.drmtoday.com/license-proxy-widevine/cenc/` dans l'en-tête `x-dt-auth-token`.
- Replay : l'API des dossiers renvoie d'abord des dossiers de marques (Paris Première, Téva…). `FOLDERS` liste les genres réellement utiles, dans l'ordre voulu.
- Épisodes : les titres ont la forme `S23 E7 - Titre`, d'où sont tirés saison et numéro.
- Un replay en HLS clair se lit sans compte ; la session n'est exigée que pour un replay chiffré.
- Recherche : index Algolia de 6play (`nhacvivxxk-dsn.algolia.net`, clé de recherche publique reprise du plugin Kodi). Il couvre tout le catalogue et tolère les fautes.

## TF1+ (`Tf1.kt`)

- Login : Gigya (`compte.tf1.fr/accounts.login`) puis `www.tf1.fr/token/gigya/web` avec la liste `consent_ids`.
- Direct : `mediainfo.tf1.fr/mediainfocombo/L_{code}` avec `Authorization: Bearer`.
- Replay : GraphQL par requêtes enregistrées (`id=483ce0f` pour les programmes, `id=a6f9cf0e` pour les vidéos). Le filtre de chaîne attend le slug en minuscules ; en majuscules il renvoie zéro résultat sans erreur.
- Pas de recherche distante : elle se fait sur les programmes chargés.

## RMC+ (`RmcPlus.kt`)

RMC BFM Play est devenu RMC+ en 2026. L'ancien SSO (`sso.rmcbfmplay.com`) répond 504 et ne doit plus être utilisé.

- Login : `POST connect.rmcbfm.com/api/sign-in?model=androidtv-ott` avec `{email, password, clientId}` → `AuthenticationResult.IdToken` (AWS Cognito). Le `clientId` est public, relevé dans le JS de rmcplus.fr (`getEffectiveAuthenticationClientId`). S'il est un jour refusé, le relever à nouveau.
- Direct : `bff.rmcplus.fr/v1/composant/contenu/{slug}?source=cms&type=player&model=androidtv-ott` avec `Authorization: Bearer`. Le bloc `video` n'apparaît qu'avec un jeton valide ; sans lui la réponse est un 200 sans `video`.
- DRM : `video.drm.play_token` (JWT, environ une heure) dans `x-dt-auth-token`, vers DRMtoday.
- Replay : le BFF est une arborescence de pages. L'accueil (`/page?page_type=default&page_id=accueil`) contient des rayons, souvent vides et à charger par leur `endpoint`. Un élément pointe vers une page lecteur (`page_type=player`, lisible), une fiche programme, ou une page catégorie qui contient d'autres rayons. `RmcPlus.episodes` gère les trois cas, et `refId` contient le chemin d'API.
- Recherche : `/recherche?query=`.

## Ajouter ou réparer un fournisseur

1. Reproduire l'appel hors de l'app (attention au piège Dailymotion ci-dessus) et comparer avec le plugin Kodi.
2. Écrire le parseur comme fonction `internal` pure et le couvrir dans `ParsersTest`.
3. Ajouter un cas dans `LiveProvidersTest` si l'appel ne demande pas de compte.
4. Brancher dans `Catalog` (direct, replay, recherche).
