#!/usr/bin/env python3
"""Uploads the forecast of a crossing to Firestore, where the app downloads it from.

    python3 tools/pronosticos/subir.py <folder>

The folder has the screenshots (.jpg) and a pronostico.json:

    {
      "derrota": "San Isidro → Colonia",
      "dia": "2027-01-03",
      "revisado": "2027-01-01 12:30",
      "fuentes": [{"nombre": "Windguru Colonia", "horas": ["03h 12/18 48°", "2027-01-04 06h 9/12 90°"]}],
      "notas": [{"titulo": "Canal Costanero", "texto": "09 h: través a babor, G1"}]
    }

`revisado` is now if it is missing. Each hour is `HHh speed/gust direction°`, in knots and from where it blows; the gust and the
direction can be missing (`03h 12`), and a date in front is for the days after the first. Uploading the same `dia` and
`revisado` again replaces it. Everything goes in a single write: the app never sees half a forecast.

The project, the key and the account are in ~/.config/kailua/pronosticos.env. With FIRESTORE_EMULATOR_HOST it goes there.
"""
import base64
import datetime as dt
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import urllib.error
import urllib.request
from zoneinfo import ZoneInfo

CONFIG = pathlib.Path("~/.config/kailua/pronosticos.env").expanduser()
ZONE = ZoneInfo("America/Argentina/Buenos_Aires")
MAX_IMAGE = 1_000_000  # a Firestore document takes 1 MiB
MAX_TOTAL = 7_000_000  # a write takes 10 MiB, and base64 adds a third
HOUR = re.compile(r"(?:(\d{4}-\d\d-\d\d) )?(\d{1,2})h (\d+(?:\.\d+)?)(?:/(\d+(?:\.\d+)?))?(?: (\d{1,3})°?)?")


def parse_hour(text, day):
    match = HOUR.fullmatch(text.strip())
    if not match:
        raise ValueError(f"no se entiende la hora {text!r}: va como '03h 12/18 48°'")
    date, hour, knots, gust, from_deg = match.groups()
    at = dt.datetime.combine(dt.date.fromisoformat(date) if date else day, dt.time(int(hour)), ZONE)
    reading = {"ms": int(at.timestamp() * 1000), "nudos": float(knots)}
    if gust:
        reading["racha"] = float(gust)
    if from_deg:
        if int(from_deg) > 360:
            raise ValueError(f"la dirección no puede ser {from_deg}° en {text!r}")
        reading["desde"] = float(int(from_deg) % 360)
    return reading


def parse_source(source, day):
    hours = [parse_hour(text, day) for text in source["horas"]]
    if any(after["ms"] <= before["ms"] for before, after in zip(hours, hours[1:])):
        raise ValueError(f"las horas de {source['nombre']} no van en orden: si pasan de día, la fecha va adelante")
    return {"nombre": source["nombre"], "horas": hours}


def image_title(name, day):
    """`windguru-san-isidro-2027-01-03.jpg` → `Windguru san isidro`."""
    words = re.sub(rf"-?{day}(-\d\d)?", "", pathlib.Path(name).stem).replace("-", " ").strip()
    return words[:1].upper() + words[1:]


def read_forecast(folder, now):
    """The document, and the bytes of each screenshot by its id."""
    data = json.loads((folder / "pronostico.json").read_text())
    day = dt.date.fromisoformat(data["dia"])
    reviewed = dt.datetime.strptime(data["revisado"], "%Y-%m-%d %H:%M").replace(tzinfo=ZONE) if "revisado" in data else now
    images, listed = {}, []
    for path in sorted(folder.glob("*.jpg"), key=lambda path: (path.name.startswith("ogimet"), path.name)):
        content = path.read_bytes()
        if len(content) > MAX_IMAGE:
            raise ValueError(f"{path.name} pesa {len(content) // 1000} kB: el máximo es {MAX_IMAGE // 1000}")
        image_id = hashlib.sha256(content).hexdigest()[:20]
        if image_id not in images:
            images[image_id] = content
            listed.append({"id": image_id, "titulo": image_title(path.name, data["dia"])})
    if sum(map(len, images.values())) > MAX_TOTAL:
        raise ValueError(f"las capturas pesan más de {MAX_TOTAL // 1_000_000} MB entre todas")
    document = {
        "derrota": data["derrota"],
        "dia": day.isoformat(),
        "revisado": reviewed.astimezone(dt.timezone.utc),
        "fuentes": [parse_source(source, day) for source in data.get("fuentes", [])],
        "notas": [{"titulo": note["titulo"], "texto": note["texto"]} for note in data.get("notas", [])],
        "capturas": listed,
    }
    if not document["fuentes"] and not listed:
        raise ValueError("no hay ni viento ni capturas para subir")
    return f"{day}-{reviewed:%Y%m%d%H%M}", document, images


def typed(value):
    """As Firestore wants each value: with its type."""
    if isinstance(value, dict):
        return {"mapValue": {"fields": {name: typed(item) for name, item in value.items()}}}
    if isinstance(value, list):
        return {"arrayValue": {"values": [typed(item) for item in value]}}
    if isinstance(value, bytes):
        return {"bytesValue": base64.b64encode(value).decode()}
    if isinstance(value, dt.datetime):
        return {"timestampValue": value.strftime("%Y-%m-%dT%H:%M:%SZ")}
    if isinstance(value, int):
        return {"integerValue": str(value)}
    if isinstance(value, float):
        return {"doubleValue": value}
    return {"stringValue": value}


def read_config():
    if not CONFIG.exists():
        raise ValueError(f"falta {CONFIG}")
    lines = (line.split("=", 1) for line in CONFIG.read_text().splitlines() if "=" in line and not line.startswith("#"))
    return {name.strip(): value.strip().strip("\"'") for name, value in lines}


def access_token(config):
    gcloud = config.get("KAILUA_GCLOUD") or shutil.which("gcloud") or "gcloud"
    command = [gcloud, "auth", "print-access-token", f"--account={config['KAILUA_GCLOUD_ACCOUNT']}"]
    return subprocess.run(command, check=True, capture_output=True, text=True).stdout.strip()


def upload(config, forecast_id, document, images):
    emulator = os.environ.get("FIRESTORE_EMULATOR_HOST")
    project = config["KAILUA_FIREBASE_PROJECT"]
    database = f"projects/{project}/databases/(default)"
    parent = f"{database}/documents/barcos/{config['KAILUA_FORECAST_KEY']}/pronosticos/{forecast_id}"

    def write(name, fields):
        return {"update": {"name": name, "fields": typed(fields)["mapValue"]["fields"]}}

    writes = [write(f"{parent}/capturas/{image_id}", {"jpg": content}) for image_id, content in images.items()]
    request = urllib.request.Request(
        f"{f'http://{emulator}' if emulator else 'https://firestore.googleapis.com'}/v1/{database}/documents:commit",
        data=json.dumps({"writes": [*writes, write(parent, document)]}).encode(),
        headers={
            "Authorization": f"Bearer {'owner' if emulator else access_token(config)}",
            "Content-Type": "application/json",
            "x-goog-user-project": project,
        },
    )
    with urllib.request.urlopen(request, timeout=90) as response:
        response.read()


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    try:
        forecast_id, document, images = read_forecast(pathlib.Path(sys.argv[1]), dt.datetime.now(ZONE))
        upload(read_config(), forecast_id, document, images)
    except urllib.error.HTTPError as error:
        sys.exit(f"Firestore contestó {error.code}: {error.read().decode(errors='replace')[:500]}")
    except subprocess.CalledProcessError as error:
        sys.exit(f"gcloud no dio acceso: {error.stderr.strip()}")
    except KeyError as error:
        sys.exit(f"falta el dato {error}")
    except (ValueError, OSError) as error:
        sys.exit(str(error))
    print(f"Subido: {document['derrota']}, {document['dia']}, con {len(images)} capturas.")


if __name__ == "__main__":
    main()
