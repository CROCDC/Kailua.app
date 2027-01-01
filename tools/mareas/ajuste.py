"""Ajusta la marea de la luna y mide cuánto erra. Escribe TideConstants.kt.

    pip install numpy pandas
    python3 tools/mareas/ajuste.py

Baja los históricos públicos de la CARP (Pilote Norden y Colonia) y del INA (San Fernando y Buenos Aires). Primero prueba:
ajusta con 2022-2025 y compara con lo que pasó desde 2026. De ahí salen FADE, DRIFT y MARGIN, en TideOutlook.kt. Después ajusta con todo.
"""
import io
import json
import pathlib
import urllib.request
import zipfile

import numpy as np
import pandas as pd

TARGET = pathlib.Path(__file__).parents[2] / "core/domain/src/main/kotlin/app/kailua/core/domain/river/TideConstants.kt"
CARP = "https://www.comisionriodelaplata.org/historicos/{}_tide.zip"
INA = "https://alerta.ina.gob.ar/a5/obs/puntual/series/{}/observaciones?timestart={}-01-01&timeend={}-01-01&format=json"
SINCE, TEST_FROM = 2022, "2026-01-01"
EPOCH, J2000 = pd.Timestamp("2020-01-01"), pd.Timestamp("2000-01-01 12:00")
NORDEN_ZERO = 0.35  # lo que suma el SHN para llevar el cero de la CARP al plano de reducción; el INA lo publica ya sumado

SPEEDS = {
    "M2": 28.9841042, "S2": 30.0, "N2": 28.4397295, "K2": 30.0821373, "K1": 15.0410686, "O1": 13.9430356,
    "P1": 14.9589314, "Q1": 13.3986609, "M4": 57.9682084, "MS4": 58.9841042, "MN4": 57.4238337, "L2": 29.5284789,
    "NU2": 28.5125831, "MU2": 27.9682084, "2N2": 27.8953548, "SA": 0.0410686, "SSA": 0.0821373, "S1": 15.0,
    "MSF": 1.0158958, "MM": 0.5443747, "J1": 15.5854433, "M6": 86.9523127, "MK3": 44.0251729, "MO3": 42.9271398,
}


def nodal(name, node):
    """Lo mismo que Harmonics.kt."""
    m2 = 1 - 0.037 * np.cos(node)
    if name in ("M2", "N2", "NU2", "MU2", "2N2", "L2", "MS4"):
        return m2, -2.1 * np.sin(node)
    if name in ("M4", "MN4"):
        return m2**2, -4.2 * np.sin(node)
    return {
        "O1": (1.009 + 0.187 * np.cos(node), 10.8 * np.sin(node)),
        "Q1": (1.009 + 0.187 * np.cos(node), 10.8 * np.sin(node)),
        "K1": (1.006 + 0.115 * np.cos(node), -8.9 * np.sin(node)),
        "K2": (1.024 + 0.286 * np.cos(node), -17.7 * np.sin(node)),
    }.get(name, (np.ones_like(node), np.zeros_like(node)))


def matrix(times):
    hours = np.asarray((times - EPOCH) / pd.Timedelta("1h"))
    node = np.radians(125.0445 - 0.0529539 * np.asarray((times - J2000) / pd.Timedelta("1D")))
    columns = [np.ones(len(times))]
    for name, speed in SPEEDS.items():
        factor, shift = nodal(name, node)
        angle = np.radians(speed * hours + shift)
        columns += [factor * np.cos(angle), factor * np.sin(angle)]
    return np.column_stack(columns)


def fit(levels):
    """Mínimos cuadrados, sin que las sudestadas tuerzan el resultado."""
    design, weight = matrix(levels.index), np.ones(len(levels))
    for _ in range(8):
        found = np.linalg.lstsq(design * weight[:, None], levels.values * weight, rcond=None)[0]
        error = levels.values - design @ found
        weight = np.sqrt(1 / (1 + (error / (2.4 * np.median(np.abs(error)) / 0.6745)) ** 2))
    return found


def clean(levels):
    levels = levels[(levels > -2) & (levels < 4.6)].sort_index()
    levels = levels[levels.index >= f"{SINCE}-01-01"]
    levels = levels.groupby(levels.index.round("6min")).median()
    levels = levels[(levels - levels.rolling("3h", center=True).median()).abs() < 0.6]
    return levels[levels.index.minute % 30 == 0] if len(levels) > 60_000 else levels


def read(url):
    with urllib.request.urlopen(url, timeout=120) as answer:
        return answer.read()


def carp(name, zero=0.0):
    archive = zipfile.ZipFile(io.BytesIO(read(CARP.format(name))))
    years = [f for f in archive.namelist() if f.endswith(".csv") and int(f[-8:-4]) >= SINCE]
    table = pd.concat(pd.read_csv(archive.open(f), header=None, usecols=[0, 1], names=["at", "level"], dtype=str, encoding="latin1") for f in years)
    at = pd.to_datetime(table["at"], errors="coerce", format="%Y-%m-%d %H:%M:%S") + pd.Timedelta("3h")  # viene en hora argentina
    levels = pd.Series(pd.to_numeric(table["level"], errors="coerce").values, index=at)
    return clean(levels[levels.index.notna()].dropna() + zero)


def ina(series):
    rows = [row for year in range(SINCE, pd.Timestamp.now().year + 1) for row in json.loads(read(INA.format(series, year, year + 1)))]
    at = pd.to_datetime([row["timestart"] for row in rows], format="ISO8601").tz_localize(None)
    return clean(pd.Series([row["valor"] for row in rows], index=at, dtype=float).dropna())


def test(name, levels):
    past, later = levels[levels.index < TEST_FROM], levels[levels.index >= TEST_FROM]
    wind = (later - matrix(later.index) @ fit(past)).resample("30min").mean()
    change = wind - wind.shift(2)
    print(f"\n{name}: solo con la luna erra {wind.std():.2f} m")
    for hours in (1, 2, 3, 4, 6, 9, 12, 18, 24):
        after = wind.shift(-2 * hours)
        known = wind.notna() & after.notna() & change.notna()
        design = np.column_stack([wind[known], change[known]])
        fade, drift = np.linalg.lstsq(design, after[known].values, rcond=None)[0]
        error = (after[known] - design @ [fade, drift]).abs()
        print(f"  a {hours:2} h: FADE {fade:.2f}  DRIFT {drift:.2f}  MARGIN {error.quantile(0.9):.2f}")


def kotlin(stations):
    lines = [
        "package app.kailua.core.domain.river", "", "/**",
        " * Generado por `tools/mareas/ajuste.py`: no se toca a mano. Ajustado a lo medido desde 2022 por la CARP (Pilote Norden y",
        " * Colonia) y por las escalas que publica el INA (San Fernando y Buenos Aires).", " *",
        " * Cada onda lleva su velocidad en grados por hora y cuánto mueve el agua, en metros: la parte del coseno y la del seno, desde",
        " * el 1/1/2020 a las 0 UTC.", " */", "internal object TideConstants {", "", "    val SPEEDS = mapOf(",
    ]
    lines += [f'        "{name}" to {speed},' for name, speed in SPEEDS.items()] + ["    )", "", "    val STATIONS = mapOf("]
    for station, found in stations.items():
        lines += [f"        TideStation.{station} to Harmonics(", f"            mean = {found[0]:.4f},", "            waves = mapOf("]
        lines += [f'                "{name}" to Wave({found[1 + 2 * i]:.5f}, {found[2 + 2 * i]:.5f}),' for i, name in enumerate(SPEEDS)]
        lines += ["            ),", "        ),"]
    return "\n".join(lines + ["    )", "}"]) + "\n"


if __name__ == "__main__":
    measured = {"SAN_FERNANDO": ina(52), "BUENOS_AIRES": ina(85), "NORDEN": carp("Norden", NORDEN_ZERO), "COLONIA": carp("Colonia")}
    for station, levels in measured.items():
        test(station, levels)
    TARGET.write_text(kotlin({station: fit(levels) for station, levels in measured.items()}))
