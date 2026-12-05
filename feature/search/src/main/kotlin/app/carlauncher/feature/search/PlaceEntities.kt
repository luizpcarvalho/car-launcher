package app.carlauncher.feature.search

import app.carlauncher.core.data.entity.RecentPlaceEntity
import app.carlauncher.core.data.entity.SavedPlaceEntity
import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.Place
import app.carlauncher.core.model.PlaceKind

/** Conversions Place <-> entidades Room (busca/favoritos/recents, Etapa 9). */

fun Place.toSavedEntity(
    label: String,
    createdAtMs: Long,
): SavedPlaceEntity =
    SavedPlaceEntity(
        id = id,
        label = label,
        name = name,
        context = context,
        lat = position.lat,
        lon = position.lon,
        kind = kind.name,
        createdAtMs = createdAtMs,
    )

fun Place.toRecentEntity(usedAtMs: Long): RecentPlaceEntity =
    RecentPlaceEntity(
        id = id,
        name = name,
        context = context,
        lat = position.lat,
        lon = position.lon,
        kind = kind.name,
        usedAtMs = usedAtMs,
    )

fun SavedPlaceEntity.toPlace(): Place =
    Place(
        id = id,
        name = name,
        context = context,
        position = LatLon(lat, lon),
        kind = kind.toPlaceKindOrOther(),
        isApproximate = false,
    )

fun RecentPlaceEntity.toPlace(): Place =
    Place(
        id = id,
        name = name,
        context = context,
        position = LatLon(lat, lon),
        kind = kind.toPlaceKindOrOther(),
        isApproximate = false,
    )

private fun String.toPlaceKindOrOther(): PlaceKind =
    runCatching { PlaceKind.valueOf(this) }.getOrDefault(PlaceKind.Other)
