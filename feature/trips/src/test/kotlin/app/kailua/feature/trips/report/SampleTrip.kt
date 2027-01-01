package app.kailua.feature.trips.report

import app.kailua.core.domain.DataSource
import app.kailua.core.domain.normalize180
import app.kailua.core.domain.trips.Engine
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.Sample
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripEvent
import app.kailua.core.domain.trips.TripRecord
import app.kailua.core.nmea.GeoPoint
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Un rato con el mismo rumbo. */
internal data class Course(val minutes: Int, val cogDeg: Double, val knots: Double)

/** Una salida como las de verdad: sale a motor, da bordes contra un sudeste que refresca, riza, y vuelve en popa. */
internal object SampleTrip {
    val startMs: Long = ZonedDateTime.of(2026, 12, 26, 10, 4, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun at(minute: Int): Long = startMs + minute * 60_000L

    val courses = listOf(
        Course(22, 45.0, 4.8), Course(45, 90.0, 5.6), Course(40, 185.0, 5.9), Course(35, 92.0, 6.3), Course(30, 182.0, 6.1),
        Course(12, 300.0, 3.2), Course(70, 318.0, 6.4), Course(25, 290.0, 5.5), Course(20, 300.0, 4.6),
    )

    val events = listOf(
        TripEvent.EngineChanged(at(0), Engine.INBOARD, 50),
        TripEvent.SailsChanged(at(19), Sails(Mainsail.FULL)),
        TripEvent.SailsChanged(at(21), Sails(Mainsail.FULL, "Génova 1")),
        TripEvent.EngineChanged(at(22), null),
        TripEvent.Note(at(70), "Delfines por la aleta de babor 🐬, tres (o cuatro)"),
        TripEvent.SailsChanged(at(108), Sails(Mainsail.REEF_1, "Génova 1")),
        TripEvent.SailsChanged(at(142), Sails(Mainsail.REEF_2, "Foque")),
        TripEvent.SailsChanged(at(173), Sails(Mainsail.REEF_1, "Foque")),
        TripEvent.EngineChanged(at(173), Engine.OUTBOARD, 25),
        TripEvent.EngineChanged(at(184), null),
        TripEvent.SailsChanged(at(200), Sails(Mainsail.FULL, "Génova 1")),
        TripEvent.EngineChanged(at(254), Engine.INBOARD, 75),
        TripEvent.SailsChanged(at(262), Sails()),
    )

    fun samples(courses: List<Course> = this.courses, wind: Boolean = true, positions: Boolean = true, missing: IntRange? = null): List<Sample> {
        val steps = courses.flatMap { course -> List(course.minutes * 60) { course } }
        var position = GeoPoint(-34.675, -57.92)
        return steps.mapIndexedNotNull { second, course ->
            val minute = second / 60.0
            val knots = course.knots + 0.5 * sin(second / 47.0) + 0.25 * sin(second / 11.0)
            val cog = course.cogDeg + 4 * sin(second / 90.0)
            position = GeoPoint(
                position.latitude + knots / 3600 / 60 * cos(Math.toRadians(cog)),
                position.longitude + knots / 3600 / 60 * sin(Math.toRadians(cog)) / cos(Math.toRadians(position.latitude)),
            )
            if (missing != null && second / 60 in missing) return@mapIndexedNotNull null
            val windKnots = 9 + 5 * sin(minute / 95) + 1.5 * sin(second / 130.0) + 0.8 * sin(second / 17.0)
            val windFrom = 138 + 12 * sin(minute / 60) + 5 * sin(second / 200.0)
            // El aparente es el real más el del propio andar.
            val angle = Math.toRadians(windFrom - cog)
            val ahead = windKnots * cos(angle) + knots
            val aside = windKnots * sin(angle)
            Sample(
                atMs = startMs + second * 1000L,
                position = position.takeIf { positions },
                sogKnots = knots.takeIf { positions },
                cogDeg = cog.takeIf { positions },
                awaDeg = normalize180(Math.toDegrees(atan2(aside, ahead))).takeIf { wind },
                awsKnots = hypot(ahead, aside).takeIf { wind },
            )
        }
    }

    fun analysis(
        samples: List<Sample> = samples(),
        events: List<TripEvent> = this.events,
        minutes: Int? = courses.sumOf { it.minutes },
        source: DataSource = DataSource.LIVE,
    ) = TripAnalysis(TripRecord(Trip(7, startMs, minutes?.let(::at), source), samples, events), alignmentDeg = 0.0)
}
