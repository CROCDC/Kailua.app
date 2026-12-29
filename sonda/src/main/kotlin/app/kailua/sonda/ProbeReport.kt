package app.kailua.sonda

import java.util.Locale

/** El resultado en texto, para mandarlo tal cual. */
fun ProbeState.report(header: List<String>): String = buildString {
    header.forEach(::appendLine)
    appendLine("Duración: ${clock(nowMs - startedMs)}")
    appendLine()
    appendLine("ANEMÓMETRO")
    anemometer.checks().forEach { (label, seen) -> appendLine("  ${if (seen) "sí" else "no"}  $label") }
    phases.forEachIndexed { index, phase ->
        val end = phases.getOrNull(index + 1)?.startedMs ?: nowMs
        appendLine()
        appendLine("FASE ${phase.number} · ${clock(end - phase.startedMs)} · ${phase.summary(end)}")
        phase.details(end).forEach { appendLine("  $it") }
    }
    appendLine()
    appendLine("EVENTOS")
    log.forEach { appendLine("  +${clock(it.atMs - startedMs)}  ${it.text}") }
}

fun Phase.summary(untilMs: Long): String = "$lines frases · ${decimal(perSecond(lines, untilMs))} por segundo"

fun Phase.details(untilMs: Long): List<String> = buildList {
    if (byType.isNotEmpty()) {
        add(byType.entries.sortedByDescending { it.value }
            .joinToString(" · ") { (type, count) -> "$type ${decimal(perSecond(count, untilMs))}/s" })
    }
    gpsStepMs?.let { add("Paso del GPS (RMC): ${decimal(it.first / 1000.0)} a ${decimal(it.last / 1000.0)} s") }
    add("Checksum malo: $badChecksums · basura: $garbage · silencio más largo: ${decimal(longestGapAt(untilMs) / 1000.0)} s")
    add(
        if (drops.isEmpty()) "Sin cortes"
        else "Cortes: " + drops.entries.joinToString(" · ") { (cause, count) -> "${cause.label} ×$count" },
    )
}

fun decimal(value: Double): String = String.format(Locale.forLanguageTag("es-AR"), "%.1f", value)

fun clock(ms: Long): String {
    val seconds = ms / 1000
    val minutes = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:$minutes" else minutes
}
