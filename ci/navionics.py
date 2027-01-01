#!/usr/bin/env python3
"""La salida que empieza sola por lo que hay en Navionics, en un Android de verdad.

Usa el APK que se publica y un Navionics falso (ci/navionics), con el mismo paquete y los mismos nombres de vista que el de
verdad. No lee la pantalla con uiautomator: mientras mira, Android apaga los permisos de accesibilidad, que es lo que se prueba.

Uso: navionics.py <apk> <apk del navionics falso>     (necesita un emulador con `adb root`)
"""
import sqlite3
import sys
import time

from resistencia import APP, Gateway, adb, app_log, expect, prepare, report, shell, step, trip_tables, wait_for

NAVIONICS = "it.navionics.singleAppMarineLakesHD"
SERVICE = f"{APP}/app.kailua.feature.navionics.NavionicsService"
SEEN = "Navionics: hay una ruta activa o un trazado en curso"


class Boat(Gateway):
    """Anda a la velocidad que se le diga."""

    knots = 0.0

    @classmethod
    def sog(cls, second):
        return cls.knots


def trips():
    try:
        return trip_tables()[0]
    except sqlite3.OperationalError:  # todavía no la creó
        return []


def navionics(shows):
    shell(f"am start -W -n {NAVIONICS}/it.navionics.falso.MapActivity --es muestra {shows}")


def leave_with(boat, apk, shows):
    step(f"Amarrado, con Navionics adelante: {shows}")
    Boat.knots = 0.0
    connections = boat.connections
    prepare(apk)
    shell(f"settings put secure enabled_accessibility_services {SERVICE}")
    shell("settings put secure accessibility_enabled 1")
    shell(f"am start -W -n {APP}/.MainActivity")
    wait_for("se conectó", lambda: boat.connections > connections, 60)
    navionics("nada")
    wait_for("ve que no hay nada", lambda: "Navionics: sin ruta ni trazado" in app_log(), 30)

    navionics("planificando")
    Boat.knots = 4.0
    time.sleep(25)
    expect(SEEN not in app_log() and not trips(), "una ruta que se está planificando no empieza la salida")
    Boat.knots = 0.0
    time.sleep(5)

    navionics(shows)
    wait_for("lo ve", lambda: SEEN in app_log(), 30)
    time.sleep(15)
    expect(not trips(), "quieto todavía no salió")
    shell("input keyevent HOME")
    Boat.knots = 4.0
    # Sin Navionics haría falta un minuto.
    started = wait_for("la salida empieza sola apenas se mueve, sin preguntar", trips, 30)
    expect(len(started) == 1 and started[0][1] is None, f"una, y en curso {started}")
    expect("con una ruta o un trazado en Navionics: la salida empieza sola" in app_log(), "y dice por qué")
    crashes = [line for line in adb("logcat", "-d", "-b", "crash").splitlines() if APP in line]
    expect(not crashes, f"ningún error en el log {crashes[:3]}")


def main():
    apk, fake = sys.argv[1:]
    boat = Boat()
    try:
        adb("install", "-r", fake)
        for shows in ("trazado", "ruta"):
            leave_with(boat, apk, shows)
    except Exception as error:
        report("Prueba con Navionics", error, boat)
        print(shell("dumpsys accessibility", check=False)[:3000])
        sys.exit(1)
    step("Todo bien")


if __name__ == "__main__":
    main()
