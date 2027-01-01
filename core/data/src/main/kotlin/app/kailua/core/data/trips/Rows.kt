package app.kailua.core.data.trips

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripSummary
import app.kailua.core.domain.trips.WHOLE_SAIL
import app.kailua.core.nmea.GeoPoint

/** Cómo se guarda cada cosa. Estas palabras ya están escritas en el equipo: no cambiarlas. */
private const val SAILS = "velas"
private const val ENGINE = "motor"
private const val OUTBOARD = "fuera de borda"
private const val NOTE = "nota"

internal fun TripRow.toTrip() = Trip(id, startedMs, endedMs, DataSource.valueOf(source))

internal fun TripRow.toSummary() = TripSummary(
    trip = toTrip(),
    miles = summary?.miles ?: 0.0,
    sailingMs = summary?.sailingMs ?: 0,
    engineMs = summary?.engineMs ?: 0,
    gapMs = summary?.gapMs ?: 0,
    averageSogKnots = summary?.averageSogKnots,
    maxSogKnots = summary?.maxSogKnots,
    minTwsKnots = summary?.minTwsKnots,
    maxTwsKnots = summary?.maxTwsKnots,
    steadyMs = summary?.steadyMs ?: 0,
)

internal fun TripSummary.toColumns() = SummaryColumns(
    miles, sailingMs, engineMs, gapMs, averageSogKnots, maxSogKnots, minTwsKnots, maxTwsKnots, steadyMs,
)

internal fun SampleRow.toSample() = Sample(
    atMs = atMs,
    position = place(latitude, longitude),
    sogKnots = sogKnots,
    cogDeg = cogDeg,
    awaDeg = awaDeg,
    awsKnots = awsKnots,
    aisHeard = aisHeard,
    aisSent = place(aisSentLatitude, aisSentLongitude),
)

private fun place(latitude: Double?, longitude: Double?) =
    if (latitude != null && longitude != null) GeoPoint(latitude, longitude) else null

internal fun Sample.toRow(tripId: Long) = SampleRow(
    tripId, atMs, position?.latitude, position?.longitude, sogKnots, cogDeg, awaDeg, awsKnots,
    aisHeard, aisSent?.latitude, aisSent?.longitude,
)

internal fun EventRow.toEvent(): TripEvent = when (kind) {
    SAILS -> TripEvent.SailsChanged(atMs, Sails(Mainsail.valueOf(mainsail!!), headsail, headsailPercent ?: WHOLE_SAIL))
    ENGINE -> TripEvent.EngineChanged(atMs, Engine.INBOARD.takeIf { engineOn!! }, text?.toIntOrNull())
    OUTBOARD -> TripEvent.EngineChanged(atMs, Engine.OUTBOARD, text?.toIntOrNull())
    else -> TripEvent.Note(atMs, text.orEmpty())
}

internal fun TripEvent.toRow(tripId: Long): EventRow = when (this) {
    is TripEvent.SailsChanged -> EventRow(
        tripId = tripId,
        atMs = atMs,
        kind = SAILS,
        mainsail = sails.mainsail.name,
        headsail = sails.headsail,
        headsailPercent = sails.headsailPercent.takeIf { sails.headsail != null },
    )
    is TripEvent.EngineChanged -> EventRow(
        tripId = tripId,
        atMs = atMs,
        kind = if (engine == Engine.OUTBOARD) OUTBOARD else ENGINE,
        engineOn = engine != null,
        text = powerPercent?.toString(),
    )
    is TripEvent.Note -> EventRow(tripId = tripId, atMs = atMs, kind = NOTE, text = text)
}
