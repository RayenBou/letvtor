package com.letvtor.model

data class Drm(val licenseServer: String, val headers: Map<String, String> = emptyMap())

enum class Provider { FRANCE_TV, ARTE, NOVO19, DAILYMOTION, SIXPLAY, TF1, RMC, REPLAY }

enum class Service(val label: String, val category: String, val storageKey: String, val provider: Provider) {
    SIXPLAY("6play", "M6 Group", "creds_sixplay", Provider.SIXPLAY),
    TF1("TF1+", "TF1+", "creds_tf1", Provider.TF1),
    RMC("RMC+", "RMC+", "creds_rmc", Provider.RMC);

    companion object {
        fun of(provider: Provider): Service? = entries.firstOrNull { it.provider == provider }
    }
}

data class Channel(
    val id: String,
    val name: String,
    val category: String,
    val provider: Provider,
    val providerRef: String = "",
    val url: String = "",
    val tnt: Int? = null,
    val programTitle: String? = null,
    val programImage: String? = null,
    val locked: Boolean = false,
    val drm: Drm? = null,
)

val NEWS_TNT_NUMBERS = setOf(8, 13, 14, 15, 16)

fun List<Channel>.withoutNews(hide: Boolean): List<Channel> =
    if (hide) filterNot { it.tnt in NEWS_TNT_NUMBERS } else this

enum class ReplayGroup(val label: String, val hint: String, val service: Service?) {
    FRANCETV("france.tv", "France 2 · 3 · 4 · 5 · Info · LCP", null),
    SIXPLAY("6play", "M6 · W9 · 6ter · Gulli", Service.SIXPLAY),
    TF1("TF1+", "TF1 · TMC · TFX · LCI · Séries Films", Service.TF1),
    RMC("RMC+", "BFM · Story · Découverte · Life", Service.RMC),
    ARTE("Arte", "Séries · Documentaires · Cinéma", null),
}

enum class ReplayKind { PROGRAM, EPISODE }

data class ReplayItem(
    val group: ReplayGroup,
    val kind: ReplayKind,
    val id: String,
    val refId: String,
    val title: String,
    val programLabel: String? = null,
    val description: String? = null,
    val image: String? = null,
    val durationSec: Long? = null,
    val backdrop: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val date: String? = null,
)

data class ReplayCollection(val label: String, val items: List<ReplayItem>)

data class Stream(val url: String, val drm: Drm? = null, val programTitle: String? = null, val programImage: String? = null)

class AuthRequiredException(val service: Service) : Exception("Connexion requise : ${service.label}")
