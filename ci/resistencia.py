#!/usr/bin/env python3
"""Una navegación entera en un Android de verdad, contra un gateway falso.

Usa el APK que se publica, sin tocarle nada: el emulador cree que este proceso es el KC-2W en
192.168.4.1:10110. Con la pantalla apagada y Android en su modo de ahorro más agresivo, después
con cortes y al final matando el proceso, compara lo que mandó el gateway con lo que quedó grabado.

Uso: resistencia.py <apk> --minutes 60     (necesita un emulador con `adb root`)
"""
import argparse
import contextlib
import datetime
import html
import re
import socket
import sqlite3
import struct
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path

APP = "app.kailua"
LOGS = f"/data/data/{APP}/files/registros"
APP_LOG = f"/data/data/{APP}/files/registro-app/kailua-app.txt"
PORT = 10110
END = b"--fin-de-la-lectura--"


def adb(*args, check=True, binary=False):
    result = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)}: {result.stderr.decode()}{result.stdout.decode()}")
    return result.stdout if binary else result.stdout.decode(errors="replace").strip()


def shell(command, check=True):
    return adb("shell", command, check=check)


def pull(command):
    """Lo que escribe el comando, entero. `adb exec-out` no avisa si la conexión con el emulador
    se corta a la mitad: sin la marca del final, lo leído no sirve y se vuelve a leer."""
    for _ in range(5):
        data = adb("exec-out", f"{command}; printf %s '{END.decode()}'", binary=True, check=False)
        if data.endswith(END):
            return data[:-len(END)]
        step(f"  (se cortó la conexión con el emulador a los {len(data)} bytes: se lee de nuevo)")
        adb("wait-for-device")
        time.sleep(1)
    raise RuntimeError(f"no se pudo leer entero: {command}")


def step(text):
    print(f"[{datetime.datetime.now():%H:%M:%S}] {text}", flush=True)


def expect(condition, text):
    if not condition:
        raise AssertionError(text)
    step(f"  bien: {text}")


def wait_for(what, condition, seconds):
    start = time.monotonic()
    while time.monotonic() - start < seconds:
        value = condition()
        if value:
            step(f"  bien: {what} ({time.monotonic() - start:.0f} s)")
            return value
        time.sleep(0.5)
    raise AssertionError(f"en {seconds} s no pasó: {what}")


class Gateway:
    """Como el KC-2W: seis frases por segundo para todo el que se conecte."""

    def __init__(self):
        self.sent = []  # lo que salió por la conexión en curso
        self.connections = 0
        self.received = b""
        self.open = True
        self.client = None
        self.second = 0
        self.lock = threading.Lock()
        self.server = socket.create_server(("0.0.0.0", PORT))
        threading.Thread(target=self._accept, daemon=True).start()
        threading.Thread(target=self._talk, daemon=True).start()

    def _accept(self):
        while True:
            client, _ = self.server.accept()
            with self.lock:
                if not self.open:
                    client.close()
                    continue
                if self.client:
                    self.client.close()
                client.settimeout(5)
                self.client, self.sent = client, []
                self.connections += 1
            threading.Thread(target=self._listen, args=(client,), daemon=True).start()

    def _listen(self, client):
        """La app es de solo lectura: acá no tiene que llegar nunca nada."""
        while True:
            try:
                data = client.recv(100)
            except TimeoutError:
                continue
            except OSError:
                return
            if not data:
                return
            self.received += data

    def _talk(self):
        due = time.monotonic()
        while True:
            due += 1
            time.sleep(max(0, due - time.monotonic()))
            self.second += 1
            with self.lock:
                if not self.client:
                    continue
                try:
                    for line in self.lines(self.second):
                        self.client.sendall(f"{line}\r\n".encode())
                        self.sent.append(line)
                except OSError:
                    self.client = None

    @staticmethod
    def sog(second):
        return 1 + second % 60 / 10

    @classmethod
    def lines(cls, second):
        clock = f"{second // 3600 % 24:02}{second // 60 % 60:02}{second % 60:02}.00"
        bodies = [
            f"GNRMC,{clock},A,3440.{second % 1000:03},S,05755.250,W,{cls.sog(second):.1f},90.0,261226,,,A",
            f"WIMWV,{second * 7 % 360:03},R,{5 + second % 5}.0,M,A",
            f"WIMWV,{(second * 7 + 3) % 360:03},R,{5 + second % 4}.0,M,A",
            f"WIXDR,H,{50 + second % 40},P,3",
            "WIXDR,C,24.5,C,3,P,101320,P,4",
            "GPGGA,,,,,,0,00,,,M,,M,,",
        ]
        for body in bodies:
            checksum = 0
            for char in body:
                checksum ^= ord(char)
            yield f"${body}*{checksum:02X}"

    def cut(self):
        with self.lock:
            self.open = False
            if self.client:
                self.client.close()
            self.client = None

    def restore(self):
        self.open = True


def files():
    """Los registros, del más viejo al más nuevo. Los terminados se comprimen: mismo nombre y `.gz`."""
    names = [name.removesuffix(".gz") for name in shell(f"ls {LOGS}", check=False).split()]
    return sorted(n for n in names if n.startswith("nmea")), sorted(n for n in names if n.startswith("datos"))


def read(name):
    return pull(f"cat {LOGS}/{name} 2>/dev/null || gzip -dc {LOGS}/{name}.gz").decode()


def rows(name):
    """(hora, columnas) de cada renglón entero de la planilla."""
    lines = read(name).split("\n")[1:-1]
    return [(datetime.datetime.fromisoformat(line.split(",")[0]), line.split(",")) for line in lines]


def raw_lines(name):
    return [line[24:] for line in read(name).split("\n")[:-1] if line[24:25] != "#"]


def center(screen, text):
    """El centro del primer elemento con ese texto, o None."""
    found = re.search(rf'text="[^"]*{re.escape(text)}[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen)
    if not found:
        return None
    left, top, right, bottom = map(int, found.groups())
    return (left + right) // 2, (top + bottom) // 2


def on_screen(text):
    """Dónde está ese texto en la pantalla, o None."""
    shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
    screen = html.unescape(shell("cat /sdcard/ui.xml", check=False))
    hung = re.search(r"text=\"([^\"]*) isn't responding\"", screen)
    wait = center(screen, "Wait")
    if hung and wait and hung.group(1) != "Kailua":
        step(f"  (se colgó {hung.group(1)}, no la app: se cierra su cartel)")
        shell(f"input tap {wait[0]} {wait[1]}")
        return None  # se vuelve a mirar
    return center(screen, text)


def tap(text):
    x, y = wait_for(f"aparece «{text}»", lambda: on_screen(text), 60)
    shell(f"input tap {x} {y}")


def screen():
    """Ancho y alto, como está ahora."""
    return tuple(map(int, re.search(r"cur=(\d+)x(\d+)", shell("dumpsys window displays")).groups()))


def panel_frame():
    """Dónde está el panel, o None si no se ve."""
    for block in re.split(r"\n\s*Window #\d+ ", shell("dumpsys window windows")):
        if "APPLICATION_OVERLAY" in block and f"package={APP}" in block and "isVisible=true" in block:
            frame = re.search(r"\bframe=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
            return tuple(map(int, frame.groups())) if frame else None
    return None


def panel_pixels(frame):
    raw = pull("screencap")
    width, height, _ = struct.unpack("<III", raw[:12])
    pixels = raw[len(raw) - width * height * 4:]
    left, top, right, bottom = frame
    return b"".join(pixels[(y * width + left) * 4:(y * width + right) * 4] for y in range(top, bottom))


def trip_tables():
    """Lee la base de la app con lo último que escribió."""
    with tempfile.TemporaryDirectory() as folder:
        for suffix in ("", "-wal"):
            data = pull(f"cat /data/data/{APP}/databases/salidas.db{suffix} 2>/dev/null")
            Path(folder, f"salidas.db{suffix}").write_bytes(data)
        with contextlib.closing(sqlite3.connect(Path(folder, "salidas.db"))) as db:
            return (
                db.execute("SELECT startedMs, endedMs FROM trips").fetchall(),
                db.execute("SELECT kind, engineOn FROM events ORDER BY id").fetchall(),
                db.execute("SELECT atMs, latitude, longitude, sogKnots, awaDeg, awsKnots FROM samples ORDER BY atMs").fetchall(),
            )


def expect_live_panel(when):
    frame = wait_for(f"el panel se ve {when}", panel_frame, 30)
    before = panel_pixels(frame)
    wait_for(f"el panel sigue vivo {when}", lambda: panel_pixels(frame) != before, 10)
    return frame


def received_sogs(name):
    """(hora en que llegó, SOG) de cada posición, según el NMEA crudo."""
    return [(datetime.datetime.fromisoformat(line[:23]), float(line.split(",")[7]))
            for line in read(name).split("\n")[:-1] if "$GNRMC" in line]


def app_log():
    return pull(f"cat {APP_LOG} 2>/dev/null").decode()


def notice():
    """El título del aviso fijo."""
    record = re.search(rf"NotificationRecord\(.*?pkg={APP} .*? id=1 .*?android\.title=String \((.*?)\)\n", shell("dumpsys notification --noredact"), re.S)
    return record[1] if record else ""


def close_panel():
    """Toca la cruz: el último botón de la primera fila."""
    dp = int(re.findall(r"\d+", shell("wm density"))[-1]) / 160
    _, top, right, _ = panel_frame()
    shell(f"input tap {right - 26 * dp:.0f} {top + 23 * dp:.0f}")


def expect_all_saved(sent, saved):
    different = next((i for i, line in enumerate(sent) if saved[i:i + 1] != [line]), None)
    if different is not None:
        raise AssertionError(
            f"se mandaron {len(sent)} frases y se guardaron {len(saved)}; difieren desde la {different}:\n"
            f"mandadas  {sent[different:different + 4]}\nguardadas {saved[different:different + 4]}")
    step(f"  bien: las {len(sent)} frases que se mandaron, todas y en orden")


def expect_no_gaps(name, nmea, seconds):
    data = rows(name)
    steps = [(b[0] - a[0]).total_seconds() for a, b in zip(data, data[1:])]
    step(f"  {len(data)} renglones en {seconds:.0f} s; entre renglones de {min(steps):.3f} a {max(steps):.3f} s")
    expect(max(steps) < 1.5, "ni un segundo sin grabar")
    expect(len(data) >= seconds - 3, "un renglón por segundo")
    late = [row for _, row in data[3:] if not row[1] or not row[3] or not row[5]]
    expect(not late, f"posición, velocidad y viento en todos los renglones {late[:3]}")
    received = received_sogs(nmea)
    blink = datetime.timedelta(milliseconds=100)  # entre que llega la frase y se escribe el renglón
    for at, row in data[3:]:
        at = at.replace(tzinfo=None)
        known = [sog for when, sog in received if when <= at - blink][-1:]
        known += [sog for when, sog in received if at - blink < when <= at + blink]
        if float(row[3]) not in known:
            raise AssertionError(f"la velocidad no es la última que llegó, {known}: {row}")
    step("  bien: cada renglón tiene la última velocidad que había llegado")
    delay, when = max(((b - a).total_seconds(), a) for (a, _), (b, _) in zip(received, received[1:]))
    step(f"  lo más que tardó la red entre dos posiciones: {delay:.1f} s, a las {when:%H:%M:%S}")
    expect(delay < 6, "nunca tanto como para que un dato venciera")


def memory_mb():
    found = re.search(r"TOTAL PSS:\s+(\d+)", shell(f"dumpsys meminfo {APP}"))
    return int(found.group(1)) / 1024


def prepare(apk):
    def is_root():  # recién prendido, el emulador corta la conexión sin contestar
        adb("wait-for-device")
        adb("root", check=False)
        adb("wait-for-device")
        return shell("id -u", check=False) == "0"

    wait_for("el emulador da acceso de administrador", is_root, 60)
    shell("settings put global hide_error_dialogs 1")  # el emulador a veces se cuelga, y su cartel tapa la app
    wait_for("el emulador tiene WiFi", lambda: "Wifi is connected to" in shell("cmd wifi status", check=False), 90)
    here = "-d 192.168.4.1 -p tcp --dport 10110"
    shell(f"iptables -t nat -A OUTPUT {here} -j DNAT --to-destination 10.0.2.2:{PORT}")
    adb("uninstall", APP, check=False)
    adb("install", apk)
    shell(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
    shell(f"appops set {APP} SYSTEM_ALERT_WINDOW allow")
    shell(f"dumpsys deviceidle whitelist +{APP}")
    shell("settings put global stay_on_while_plugged_in 0")
    adb("logcat", "-c")


def sail(gateway, minutes):
    step("Abrir la app alcanza para conectarse y grabar")
    shell(f"am start -W -n {APP}/.MainActivity")
    wait_for("se conectó", lambda: gateway.connections == 1, 60)
    wait_for("está grabando", lambda: files()[1] and len(rows(files()[1][0])) > 5, 30)

    step("Empezar una salida")
    tap("Salidas")
    tap("Empezar salida")
    tap("A vela")
    wait_for("la salida empezó", lambda: on_screen("Duración"), 30)
    started = time.monotonic()

    step("Con otra app adelante")
    shell("input keyevent HOME")
    expect_live_panel("con otra app adelante")

    step("Al girar la tablet")
    shell("wm fixed-to-user-rotation enabled")  # si no, la pantalla de inicio se queda parada
    shell("settings put system accelerometer_rotation 0")
    for rotation, name in ((1, "acostada"), (0, "parada")):
        shell(f"settings put system user_rotation {rotation}")
        wait_for(f"la pantalla está {name}", lambda: (screen()[0] > screen()[1]) == (rotation == 1), 15)
        time.sleep(2)
        left, top, right, bottom = expect_live_panel(name)
        width, height = screen()
        expect(0 <= left < right <= width and 0 <= top < bottom <= height, f"el panel entra entero en {width}x{height}")
    shell("wm fixed-to-user-rotation default")

    step("El aviso fijo")
    first = wait_for("muestra velocidad y viento", lambda: re.fullmatch(r"\d+,\d kn · viento \d+,\d kn.*", notice()) and notice(), 10)
    wait_for("y se actualiza", lambda: notice() not in ("", first), 10)

    step("La cruz del panel")
    close_panel()
    wait_for("se cerró", lambda: panel_frame() is None, 10)
    time.sleep(3)
    expect(panel_frame() is None, "y no vuelve con otra app adelante")
    expect(gateway.connections == 1, "la conexión sigue")
    shell(f"am start -W -n {APP}/.MainActivity")
    time.sleep(2)
    shell("input keyevent HOME")
    expect_live_panel("al salir otra vez de Kailua")

    step(f"{minutes} minutos con la pantalla apagada y Android ahorrando")
    before_mb = memory_mb()
    pid = shell(f"pidof {APP}")
    shell("dumpsys battery unplug")
    shell("input keyevent SLEEP")
    time.sleep(2)
    shell("dumpsys deviceidle force-idle")
    for _ in range(minutes):
        time.sleep(60)
        if shell("dumpsys deviceidle get deep") != "IDLE":
            shell("dumpsys deviceidle force-idle")
    expect("Asleep" in shell("dumpsys power | grep mWakefulness=") or "Dozing" in shell("dumpsys power | grep mWakefulness="),
           "la pantalla siguió apagada")
    shell("dumpsys deviceidle unforce")
    shell("dumpsys battery reset")
    shell("input keyevent WAKEUP")
    shell("wm dismiss-keyguard")
    expect(shell(f"pidof {APP}") == pid, "el proceso es el mismo")
    expect(gateway.connections == 1, "la conexión nunca se cortó")
    expect_live_panel("al volver a prender la pantalla")
    after_mb = memory_mb()
    step(f"  memoria: {before_mb:.0f} MB antes, {after_mb:.0f} MB después")
    expect(after_mb < before_mb + 40, "la memoria no creció con el tiempo")

    [nmea], [track] = files()
    with gateway.lock:
        sent = list(gateway.sent)
    time.sleep(2)
    expect_all_saved(sent, raw_lines(nmea))
    data = rows(track)
    expect_no_gaps(track, nmea, (data[-1][0] - data[0][0]).total_seconds())

    _, _, samples = trip_tables()
    calm = [round((b - a) / 1000, 1) for (a, *_), (b, *_) in zip(samples, samples[1:]) if b - a > 1500]
    expect(len(samples) > minutes * 60 and not calm, f"la salida tampoco perdió un segundo en {len(samples)} muestras {calm}")

    step("El gateway se apaga 40 segundos")
    gateway.cut()
    time.sleep(40)
    gaps = rows(track)[-1]
    expect(not any(gaps[1][1:]), "el último renglón está vacío: ningún dato quedó congelado")
    gateway.restore()
    wait_for("se reconectó solo", lambda: gateway.connections == 2, 40)
    wait_for("volvió a grabar", lambda: rows(track)[-1][1][3], 15)

    step("Se cae la WiFi 20 segundos")
    shell("svc wifi disable")
    time.sleep(20)
    shell("svc wifi enable")
    wait_for("se reconectó solo", lambda: gateway.connections >= 3, 120)
    wait_for("volvió a grabar", lambda: rows(track)[-1][1][3], 15)
    expect_live_panel("después de los cortes")

    step("Android mata la app")
    connections = gateway.connections
    known = set(sum(files(), []))
    before = len(read(track))
    shell(f"kill -9 {shell(f'pidof {APP}')}")
    wait_for("volvió sola y se conectó", lambda: gateway.connections > connections, 90)
    wait_for("graba en archivos nuevos", lambda: len(set(sum(files(), [])) - known) == 2, 15)
    expect(len(read(track)) >= before, "lo grabado antes sigue ahí")
    wait_for("con datos", lambda: rows(files()[1][-1])[-1:] and rows(files()[1][-1])[-1][1][3], 15)
    expect_live_panel("después de que Android la mató")

    step("La salida sigue, y está entera")
    time.sleep(10)
    trips, events, samples = trip_tables()
    elapsed = time.monotonic() - started
    expect(len(trips) == 1 and trips[0][1] is None, f"es la misma salida, y sigue en curso {trips}")
    expect([on for kind, on in events if kind == "motor"] == [0], f"lo que se marcó está {events}")
    gaps = [(b - a) / 1000 for (a, *_), (b, *_) in zip(samples, samples[1:])]
    long_gaps = [round(gap) for gap in gaps if gap > 1.5]
    first_ms = samples[0][0]
    where = [f"{(a - first_ms) / 1000:.0f} s" for (a, *_), (b, *_) in zip(samples, samples[1:]) if b - a > 1500]
    step(f"  {len(samples)} muestras en {elapsed:.0f} s, huecos de {long_gaps} s, a los {where}")
    expect(2 <= len(long_gaps) <= 5, "solo faltan los cortes y la muerte de la app")
    expect(all(gap > 0 for gap in gaps), "en orden")
    expect(abs(len(samples) + sum(long_gaps) - elapsed) < 15, "entre muestras y huecos está todo el tiempo")
    complete = [row for row in samples if None not in row]
    expect(len(complete) > 0.95 * len(samples), "con posición, velocidad y viento")

    expect(gateway.received == b"", "la app nunca le escribió al gateway")
    crashes = [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if APP in l]
    expect(not crashes, f"ningún error en el log {crashes[:3]}")
    hangs = [l for l in adb("logcat", "-d", "-b", "events").splitlines() if "am_anr" in l and APP in l]
    expect(not hangs, f"la app nunca se colgó {hangs[:3]}")

    step("El registro de la app cuenta lo que pasó")
    log = app_log()
    for text in ("Arranca Kailua", "Panel cerrado con la cruz", "Sin conexión al gateway", "Sin WiFi",
                 "Memoria: la app usa", "La vez anterior terminó"):
        expect(text in log, f"dice «{text}»")
    expect("ERROR" not in log, "ningún error")
    shell(f"am crash {APP}")
    wait_for("un error que la cierra queda anotado", lambda: "ERROR La app se cerró por un error" in app_log(), 20)
    expect("\tat " in app_log(), "con el detalle")


def report(title, error, gateway):
    """Todo lo que hace falta para entender una falla sin tener el emulador a mano."""
    print(f"### {title}\n{type(error).__name__}: {error}")
    print("emulador:", adb("devices", check=False))
    adb("wait-for-device")
    print(f"conexiones: {gateway.connections}, archivos: {files()}")
    for name in sum(files(), []):
        print(f"--- {name}\n{shell(f'tail -n 8 {LOGS}/{name}', check=False)}")
    on_screen("")
    print("en pantalla:", re.findall(r'text="([^"]+)"', shell("cat /sdcard/ui.xml", check=False)))
    print("--- registro de la app\n", shell(f"tail -n 80 {APP_LOG}", check=False))
    print(shell(f"dumpsys activity services {APP}", check=False)[:3000])
    log = adb("logcat", "-d", check=False).splitlines()
    print("\n".join(line for line in log if APP in line or "AndroidRuntime" in line)[-6000:])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--minutes", type=int, default=3)
    args = parser.parse_args()
    gateway = Gateway()
    prepare(args.apk)
    try:
        sail(gateway, args.minutes)
    except Exception as error:
        report("Prueba de resistencia", error, gateway)
        sys.exit(1)
    step("Todo bien")


if __name__ == "__main__":
    main()
