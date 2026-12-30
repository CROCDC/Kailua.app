#!/usr/bin/env python3
"""Temporal: repite la actualización de la 0.5 publicada a la 0.8, tocando lo mismo que se toca en el equipo."""
import html, re, sys, time, traceback
from actualizacion import APP, GitHub, installed, open_app
from resistencia import Gateway, adb, on_screen, prepare, shell, step, tap, wait_for


def texts():
    on_screen("")
    return re.findall(r'text="([^"]+)"', html.unescape(shell("cat /sdcard/ui.xml", check=False)))[:25]


def look(what):
    step(f"{what}: build {installed()}, proceso {shell(f'pidof {APP}', check=False) or 'NINGUNO'}")
    print("   en pantalla:", texts())
    print("   adelante:", re.findall(r"topResumedActivity=.*", shell("dumpsys activity activities"))[:1])


def crashes():
    log = adb("logcat", "-d", "-b", "crash", check=False)
    print("   CIERRES POR ERROR:\n" + log[-6000:] if APP in log else "   sin cierres por error")
    log = adb("logcat", "-d", "-b", "all", check=False).splitlines()
    keys = ("PackageInstaller", "killAppForOp", "Killing", "ActivityTaskManager: Background", "Force stopping", "installation", "has died")
    print("\n".join("   " + l[:230] for l in log if APP in l and any(k in l for k in keys))[-5000:])


def switch():
    """Toca el interruptor de Android, como una persona."""
    before = shell(f"pidof {APP}")
    wait_for("pantalla del permiso", lambda: "ExternalSources" in shell("dumpsys activity activities"), 30)
    time.sleep(2)
    screen = texts()
    print("   permiso:", screen)
    tap(next(t for t in screen if re.match(r"(Allow|Permitir)", t)))
    time.sleep(3)
    print("   permiso ahora:", shell(f"appops get {APP} REQUEST_INSTALL_PACKAGES"))
    print("   el interruptor", "NO reinicia" if shell(f"pidof {APP}", check=False) == before else "REINICIA", "la app")
    shell("input keyevent BACK")


def scenario(name, folder, gateway, github, steps):
    step(f"##### {name}")
    adb("logcat", "-b", "all", "-c", check=False)
    github.publish(5)
    prepare(f"{folder}/kailua-5.apk")
    try:
        steps()
    except Exception:
        traceback.print_exc(file=sys.stdout)
    look("Al final")
    crashes()
    open_app()
    time.sleep(8)
    look("Abierta de nuevo")
    crashes()


def main():
    folder = sys.argv[1]
    gateway, github = Gateway(), GitHub(folder)
    print("Android", shell("getprop ro.build.version.release"))

    def home():
        gateway.cut()
        open_app()
        time.sleep(5)
        github.publish(8)
        shell(f"am force-stop {APP}")
        open_app()
        tap("Actualizar")
        switch()
        for _ in range(6):
            time.sleep(5)
            look("Después del permiso")

    def aboard():
        gateway.restore()
        open_app()
        tap("Salidas")
        tap("Empezar salida")
        time.sleep(20)
        github.publish(8)
        shell(f"am force-stop {APP}")
        open_app()
        tap("Actualizar")
        switch()
        wait_for("descargó y espera", lambda: on_screen("cuando te desconectes del barco"), 60)
        tap("Estado")
        tap("Desconectar")
        for _ in range(5):
            time.sleep(4)
            look("Después de desconectar")

    scenario("En casa, sin barco", folder, gateway, github, home)
    scenario("A bordo, con una salida", folder, gateway, github, aboard)
    step("Fin")


main()
