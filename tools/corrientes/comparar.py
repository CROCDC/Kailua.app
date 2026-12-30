"""Cuánto erra en la hora el modelo de corriente que usa la app, contra lo que midieron los mareógrafos.

    pip install numpy
    python3 tools/corrientes/comparar.py 2026-11-15 2026-12-29

Nadie publica la corriente medida, pero sí la altura, y el modelo da las dos. Si acierta cuándo sube el agua, acierta cuándo se
da vuelta la corriente. De acá salen, en RouteCurrents.kt: la hora y media de duda, el eje de la creciente en cada lugar y
cuánto tarda en darse vuelta desde que el agua empieza a subir.
"""
import datetime
import json
import sys
import urllib.request

import numpy as np

STATIONS = {  # serie del INA, latitud, longitud
    "San Fernando": (52, -34.43, -58.55), "Buenos Aires": (85, -34.56, -58.40), "Pilote Norden": (3345, -34.63, -57.93),
    "Colonia": (None, -34.47, -57.85),  # copia a la del Norden media hora después: ver TideStation
}
STEP = 600


def get(address):
    request = urllib.request.Request(address, headers={"User-Agent": "Kailua", "Accept": "application/json"})
    return json.load(urllib.request.urlopen(request, timeout=60))


def correlation(a, b):
    ok = ~np.isnan(a) & ~np.isnan(b)
    return np.corrcoef(a[ok], b[ok])[0, 1] if ok.sum() > 60 else np.nan


def delay(late, early, limit=24):
    """Minutos que hay que correr `early` para que se parezca lo más posible a `late`, y cuánto se parecen."""
    size = len(late)
    found = [correlation(late[max(0, k):size + min(0, k)], early[max(0, -k):size - max(0, k)]) for k in range(-limit, limit + 1)]
    best = int(np.nanargmax(found))
    return (best - limit) * STEP // 60, found[best]


def tide_only(level):
    """Sin lo que tarda más de un día, que lo hace el viento."""
    half = 25 * 3600 // STEP // 2
    return level - np.array([np.nanmean(level[max(0, i - half):i + half]) for i in range(len(level))])


def tide_rule(measured, along, turn):
    """La regla para donde el modelo no sirve: cuántas veces se anima a decir un lado, y cuántas le acierta."""
    smooth = np.convolve(np.nan_to_num(measured, nan=np.nanmean(measured)), np.ones(5) / 5, "same")
    rises = np.r_[np.diff(smooth), 0] > 0
    asked = decided = right = noticeable = 0
    for i in range(40, len(along) - 40, 3600 // STEP):
        if np.isnan(measured[i - 30:i + 30]).any():
            continue
        asked += 1
        around = {bool(rises[i + minutes * 60 // STEP]) for minutes in range(-90 - turn, 91 - turn, 30)}
        if len(around) > 1:
            continue
        decided += 1
        if abs(along[i]) >= 0.15:
            noticeable += 1
            right += (along[i] > 0) == around.pop()
    return decided / asked, right / max(noticeable, 1)


def main(start, end):
    places = STATIONS.values()
    model = get(
        "https://marine-api.open-meteo.com/v1/marine?hourly=ocean_current_velocity,ocean_current_direction,sea_level_height_msl"
        f"&latitude={','.join(str(p[1]) for p in places)}&longitude={','.join(str(p[2]) for p in places)}"
        f"&wind_speed_unit=kn&timeformat=unixtime&start_date={start}&end_date={end}")
    hours = np.array(model[0]["hourly"]["time"])
    grid = np.arange(hours[0], hours[-1], STEP)
    norden = None
    for (name, (series, *_)), place in zip(STATIONS.items(), model):
        if series is None:
            measured = np.r_[np.full(1800 // STEP, np.nan), norden[:-1800 // STEP]]
        else:
            rows = get(f"https://alerta.ina.gob.ar/a5/obs/puntual/series/{series}/observaciones?timestart={start}&timeend={end}&format=json")
            rows = sorted((datetime.datetime.fromisoformat(r["timestart"].replace("Z", "+00:00")).timestamp(), r["valor"]) for r in rows if r["valor"] is not None)
            at, value = np.array(rows).T
            measured = np.interp(grid, at, value)
            next_ = np.searchsorted(at, grid).clip(1, len(at) - 1)
            measured[np.minimum(abs(at[next_] - grid), abs(grid - at[next_ - 1])) > 5400] = np.nan
        norden = measured if name == "Pilote Norden" else norden
        hourly = {key: np.array(values, float) for key, values in place["hourly"].items()}
        level = np.interp(grid, hours, hourly["sea_level_height_msl"])
        a, b = tide_only(measured), tide_only(level)
        days = [delay(a[i:i + 288], b[i:i + 288]) for i in range(0, len(grid) - 288, 144) if (~np.isnan(a[i:i + 288])).sum() > 100]
        days = [minutes for minutes, likeness in days if likeness > 0.6]
        knots, toward = hourly["ocean_current_velocity"], np.radians(hourly["ocean_current_direction"])
        east, north = knots * np.sin(toward), knots * np.cos(toward)
        axis = np.linalg.eigh(np.cov(east, north))[1][:, 1]
        flood = np.degrees(np.arctan2(*axis)) % 180 + 180  # en creciente va río arriba, al noroeste
        along = np.interp(grid, hours, east * np.sin(np.radians(flood)) + north * np.cos(np.radians(flood)))
        turn, likeness = delay(along, np.gradient(measured))
        print(f"{name}: punto del modelo {place['latitude']:.2f} {place['longitude']:.2f}. Corriente hasta {np.nanpercentile(knots, 95):.1f} kn.")
        print(f"  La marea medida llega {np.median(days):.0f} min después que en el modelo; 8 de cada 10 veces, entre {np.percentile(days, 10):.0f} y {np.percentile(days, 90):.0f}.")
        print(f"  Creciente hacia {flood:.0f}°. Se da vuelta {turn} min después de que el agua empieza a subir (parecido {likeness:.2f}).")
        if likeness > 0.5:
            decides, hits = tide_rule(measured, along, turn)
            print(f"  Solo con la marea: dice para qué lado va en el {decides:.0%} de las horas, y coincide con el modelo en el {hits:.0%}.")


if __name__ == "__main__":
    main(*sys.argv[1:3])
