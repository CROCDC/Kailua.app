#!/usr/bin/env python3
"""La app se actualiza a sí misma en un Android de verdad, contra un GitHub falso.

Navegando descarga pero no instala; al desconectar se instala sola, sin preguntar nada. Si se
instala sin barco a la vista, después sigue buscándolo. Un APK dañado no se instala.

Uso: actualizacion.py <carpeta con kailua-1.apk, kailua-2.apk y kailua-3.apk>
Esos APK se compilan con -PreleaseApi=http://10.0.2.2:8080/release
"""
import hashlib
import html
import http.server
import json
import re
import sys
import threading
import time
from pathlib import Path

from resistencia import APP, Gateway, adb, expect, files, prepare, report, shell, step, wait_for

PORT = 8080


class GitHub:
    """Publica un solo APK, el de `build`."""

    def __init__(self, folder):
        self.folder, self.build, self.digest = Path(folder), 1, None
        github = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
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

    def release(self):
        name = f"kailua-{self.build}.apk"
        apk = self.folder / name
        digest = self.digest or hashlib.sha256(apk.read_bytes()).hexdigest()
        asset = {"name": name, "browser_download_url": f"http://10.0.2.2:{PORT}/{name}", "digest": f"sha256:{digest}"}
        return json.dumps({"assets": [asset]}).encode()


def on_screen(text):
    """El centro del primer elemento con ese texto, o None."""
    shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
    screen = html.unescape(shell("cat /sdcard/ui.xml", check=False))
    found = re.search(rf'text="[^"]*{re.escape(text)}[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen)
    if not found:
        return None
    left, top, right, bottom = map(int, found.groups())
    return (left + right) // 2, (top + bottom) // 2


def tap(text):
    x, y = wait_for(f"aparece «{text}»", lambda: on_screen(text), 60)
    shell(f"input tap {x} {y}")


def installed():
    return int(re.search(r"versionCode=(\d+)", shell(f"dumpsys package {APP}")).group(1))


def open_app():
    shell(f"am start -W -n {APP}/.MainActivity")


def updates(gateway, github):
    step("Navegando: descarga, pero no corta la grabación")
    github.publish(2)
    open_app()
    wait_for("se conectó al barco", lambda: gateway.connections == 1, 60)
    tap("Actualizar")
    wait_for("pide permiso para instalar", lambda: "ManageExternalSources" in shell("dumpsys activity activities"), 30)
    before = shell(f"pidof {APP}")
    shell(f"appops set {APP} REQUEST_INSTALL_PACKAGES allow")  # «Permitir de esta fuente»
    shell("input keyevent BACK")
    time.sleep(5)
    survived = shell(f"pidof {APP}", check=False) == before
    print(f"  el permiso {'no reinicia' if survived else 'REINICIA'} la app", flush=True)
    if not survived:
        open_app()
        wait_for("volvió a conectarse", lambda: gateway.connections == 2, 60)
        tap("Actualizar")
    connections = gateway.connections
    wait_for("descargó y espera", lambda: on_screen("cuando te desconectes del barco"), 60)
    time.sleep(20)
    expect(installed() == 1 and gateway.connections == connections, "sigue la misma versión, sin cortar la conexión")

    step("Al desconectar se instala sola")
    recorded = set(sum(files(), []))
    tap("Estado")
    tap("Desconectar")
    wait_for("quedó el build 2, sin preguntar nada", lambda: installed() == 2, 90)
    expect(recorded <= set(sum(files(), [])), "los registros siguen ahí")
    time.sleep(10)
    expect(gateway.connections == connections, "si estaba desconectada, queda desconectada")

    step("Sin barco a la vista se instala enseguida, y sigue buscándolo")
    gateway.cut()
    github.publish(3)
    open_app()
    tap("Actualizar")
    wait_for("quedó el build 3", lambda: installed() == 3, 90)
    gateway.restore()
    wait_for("se conectó sin abrir la app", lambda: gateway.connections == connections + 1, 60)

    step("Un APK dañado no se instala")
    (github.folder / "kailua-4.apk").write_bytes((github.folder / "kailua-3.apk").read_bytes()[:-1000] + bytes(1000))
    github.publish(4, digest=hashlib.sha256((github.folder / "kailua-3.apk").read_bytes()).hexdigest())
    shell(f"am force-stop {APP}")
    open_app()
    tap("Actualizar")
    wait_for("avisa que llegó dañado", lambda: on_screen("la descarga llegó dañada"), 60)
    expect(installed() == 3, "sigue el build 3")


def main():
    gateway, github = Gateway(), GitHub(sys.argv[1])
    prepare(str(github.folder / "kailua-1.apk"))
    try:
        updates(gateway, github)
    except Exception as error:
        report("Prueba de actualización", error, gateway)
        print(f"build instalado: {installed()}\n{shell('cat /sdcard/ui.xml', check=False)[:6000]}")
        sys.exit(1)
    step("Todo bien")


if __name__ == "__main__":
    main()
