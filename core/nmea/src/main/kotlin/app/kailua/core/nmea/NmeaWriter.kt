package app.kailua.core.nmea

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Arma frases con los formatos medidos a bordo. Lo usa el simulador: la app nunca transmite. */
object NmeaWriter {

    fun mwv(angleDeg: Int, speedMps: Double): String = signed("WIMWV,%d,R,%.1f,M,A".us(angleDeg, speedMps))

    fun rmc(timeUtc: LocalDateTime, position: GeoPoint, sogKnots: Double, cogDeg: Double): String = signed(
        "GNRMC,%s,A,%s,%s,%s,%s,%.1f,%.1f,%s,,,A".us(
            timeUtc.format(TIME),
            coordinate(position.latitude, degreeDigits = 2),
            if (position.latitude < 0) "S" else "N",
            coordinate(position.longitude, degreeDigits = 3),
            if (position.longitude < 0) "W" else "E",
            sogKnots,
            cogDeg,
            timeUtc.format(DATE),
        ),
    )

    fun xdr(temperatureC: Double, pressureHpa: Double): String =
        signed("WIXDR,C,%.1f,C,3,P,%.0f,P,4".us(temperatureC, pressureHpa * 100))

    fun xdrHumidity(percent: Int): String = signed("WIXDR,H,%d,P,2".us(percent))

    /** Redondea los minutos antes de separar los grados, para no escribir nunca 60 minutos. */
    private fun coordinate(value: Double, degreeDigits: Int): String {
        val thousandths = Math.round(abs(value) * 60_000)
        val minutes = thousandths % 60_000 / 1000.0
        return "%0${degreeDigits}d%06.3f".us(thousandths / 60_000, minutes)
    }

    private fun signed(body: String) = "$$body*%02X".us(NmeaParser.checksum(body))

    private fun String.us(vararg args: Any?) = String.format(Locale.US, this, *args)

    private val TIME = DateTimeFormatter.ofPattern("HHmmss.SS")
    private val DATE = DateTimeFormatter.ofPattern("ddMMyy")
}
