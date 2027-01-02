#!/usr/bin/env python3
"""La app se actualiza a sí misma en un Android de verdad, contra un GitHub falso.

Primero, desde la versión publicada, que es la que tienen los equipos. Después, entre versiones de
este código: si GitHub no contesta al abrir, insiste. Navegando descarga callada; al desconectar
pregunta si se instala, y con un toque se instala y vuelve a abrirse. Si se instala sin barco a la
vista, después sigue buscándolo. Un APK dañado no se ofrece.

Uso: actualizacion.py <carpeta con kailua-1.apk, la publicada, y kailua-2.apk, -3 y -4, de este código>
Esos APK se compilan con -PreleaseApi=http://10.0.2.2:8080/release
"""
import hashlib
import http.server
import json
import re
import sys
import threading
import time
from pathlib import Path

from resistencia import APP, Gateway, adb, expect, files, on_screen, prepare, report, shell, step, tap, wait_for

PORT = 8080


class GitHub:
    """Publica un solo APK, el de `build`."""

    def __init__(self, folder):
        self.folder, self.build, self.digest = Path(folder), 1, None
        self.failures, self.requests = 0, []
        github = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                github.requests.append(f"{time.strftime('%H:%M:%S')} {self.path}")
                if github.failures > 0:
                    github.failures -= 1
                    self.send_error(503)
                    return
                body = github.release() if self.path == "/release" else (github.folder / self.path.strip("/")).read_bytes()
                self.send_response(200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):
                pass

        server = http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()

    def publish(self, build, digest=None):
        self.build, self.digest = build, digest

    def downloads(self, build):
        return sum(request.endswith(f"/kailua-{build}.apk") for request in self.requests)

    def release(self):
        name = f"kailua-{self.build}.apk"
        apk = self.folder / name
        digest = self.digest or hashlib.sha256(apk.read_bytes()).hexdigest()
        asset = {"name": name, "browser_download_url": f"http://10.0.2.2:{PORT}/{name}", "digest": f"sha256:{digest}"}
        return json.dumps({"assets": [asset]}).encode()


def installed():
    return int(re.search(r"versionCode=(\d+)", shell(f"dumpsys package {APP}")).group(1))


def open_app():
    shell(f"am start -W -n {APP}/.MainActivity")


def allow_installing():
    """Toca el interruptor de Android, como una persona, y vuelve."""
    wait_for("pide permiso para instalar", lambda: "ExternalSources" in shell("dumpsys activity activities"), 30)
    before = shell(f"pidof {APP}")

    def allowed():
        return "allow" in shell(f"appops get {APP} REQUEST_INSTALL_PACKAGES")

    def tap_until_allowed():
        """Recién abierta, la pantalla de Android a veces pierde el toque. Prendido no se toca: se apagaría."""
        if not allowed():
            tap("Allow from this source")
            time.sleep(3)
        return allowed()

    wait_for("quedó permitido", tap_until_allowed, 60)
    time.sleep(3)
    survived = shell(f"pidof {APP}", check=False) == before
    print(f"  el permiso {'no reinicia' if survived else 'REINICIA'} la app", flush=True)
    shell("input keyevent BACK")


def in_front():
    return any(APP in line for line in shell("dumpsys activity activities").splitlines() if "topResumedActivity=" in line)


def no_crashes():
    crashes = adb("logcat", "-d", "-b", "crash", check=False)
    expect(APP not in crashes, "ningún cierre por error")


def from_published(gateway, github):
    step("Desde la versión publicada, sin barco a la vista")
    gateway.cut()
    github.publish(2)
    open_app()
    # Hasta la 0.19 el cartel era para bajarla; desde la 0.20, para instalar la que ya bajó.
    tap(wait_for("la ofrece", lambda: next((text for text in ("Instalar", "Actualizar") if on_screen(text)), None), 60))
    allow_installing()
    wait_for("quedó la de este código", lambda: installed() == 2, 90)
    gateway.restore()
    connected = gateway.connections
    # Recién ahí Android terminó de reemplazarla: abierta antes, la vuelve a cerrar.
    wait_for("sigue buscando el barco y lo encuentra", lambda: gateway.connections > connected, 60)
    open_app()
    wait_for("abre", in_front, 10)
    no_crashes()


def updates(gateway, github):
    step("Navegando: descarga, pero no corta la grabación")
    github.publish(3)
    github.failures = 1  # como si la red todavía estuviera levantando: tiene que insistir
    open_app()
    wait_for("se conectó al barco", lambda: gateway.connections == 1, 60)
    wait_for("descargó sin preguntar", lambda: github.downloads(3) == 1, 60)
    connections = gateway.connections
    time.sleep(20)
    expect(on_screen("Navegar") and not on_screen("Instalar"), "a bordo no molesta")
    expect(installed() == 2 and gateway.connections == connections, "sigue la misma versión, sin cortar la conexión")

    step("Al desconectar pregunta, y con un toque se instala")
    recorded = set(sum(files(), []))
    tap("Barco")
    tap("Desconectar")
    tap("Instalar")
    allow_installing()
    wait_for("quedó el build 3, sin preguntar nada más", lambda: installed() == 3, 90)
    wait_for("vuelve a abrirse sola", in_front, 60)
    expect(recorded <= set(sum(files(), [])), "los registros siguen ahí")
    time.sleep(10)
    expect(gateway.connections == connections, "si estaba desconectada, queda desconectada")

    step("Sin barco a la vista se instala enseguida, y sigue buscándolo")
    time.sleep(30)  # Android no actualiza en silencio dos veces seguidas la misma app
    gateway.cut()
    github.publish(4)
    shell(f"am force-stop {APP}")  # la busca al abrirse
    open_app()
    tap("Instalar")
    wait_for("quedó el build 4", lambda: installed() == 4, 90)
    wait_for("vuelve a abrirse sola", in_front, 60)
    gateway.restore()
    wait_for("se conectó sin tocar nada", lambda: gateway.connections == connections + 1, 60)

    step("Un APK dañado no se ofrece")
    (github.folder / "kailua-5.apk").write_bytes((github.folder / "kailua-4.apk").read_bytes()[:-1000] + bytes(1000))
    github.publish(5, digest=hashlib.sha256((github.folder / "kailua-4.apk").read_bytes()).hexdigest())
    shell(f"am force-stop {APP}")
    open_app()
    wait_for("la baja de nuevo", lambda: github.downloads(5) >= 2, 60)
    tap("Barco")
    tap("Desconectar")  # una buena se ofrecería a los 10 segundos
    time.sleep(15)
    expect(on_screen("Navegar") and not on_screen("Instalar"), "no la ofrece")
    expect(installed() == 4, "sigue el build 4")
    no_crashes()


def main():
    gateway, github = Gateway(), GitHub(sys.argv[1])
    try:
        prepare(str(github.folder / "kailua-1.apk"))
        from_published(gateway, github)
        prepare(str(github.folder / "kailua-2.apk"))
        gateway.connections = 0
        updates(gateway, github)
    except Exception as error:
        report("Prueba de actualización", error, gateway)
        print(f"build instalado: {installed()}, pedidos a GitHub: {github.requests}")
        sys.exit(1)
    step("Todo bien")


if __name__ == "__main__":
    main()
