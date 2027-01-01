"""python3 -m unittest discover tools/pronosticos"""
import base64
import datetime as dt
import json
import pathlib
import tempfile
import unittest

from subir import MAX_IMAGE, ZONE, image_title, parse_hour, parse_source, read_forecast, typed

DAY = dt.date(2027, 1, 3)
NOW = dt.datetime(2027, 1, 1, 12, 30, tzinfo=ZONE)


def at(day, hour):
    return int(dt.datetime(2027, 1, day, hour, tzinfo=ZONE).timestamp() * 1000)


class Hours(unittest.TestCase):
    def test_as_the_skill_writes_them(self):
        self.assertEqual({"ms": at(3, 3), "nudos": 12.0, "racha": 18.0, "desde": 48.0}, parse_hour("03h 12/18 48°", DAY))
        self.assertEqual({"ms": at(3, 15), "nudos": 9.5}, parse_hour("15h 9.5", DAY))
        self.assertEqual({"ms": at(4, 6), "nudos": 9.0, "racha": 12.0, "desde": 0.0}, parse_hour("2027-01-04 06h 9/12 360", DAY))

    def test_what_is_not_an_hour_is_rejected(self):
        for wrong in ("", "3pm 12/18", "03h 12/18 NE", "25h 12", "03h 12/18 400°"):
            with self.assertRaises(ValueError, msg=wrong):
                parse_hour(wrong, DAY)

    def test_the_next_day_needs_its_date(self):
        with self.assertRaisesRegex(ValueError, "no van en orden"):
            parse_source({"nombre": "Windguru", "horas": ["21h 12", "00h 10"]}, DAY)


class Folder(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.folder = pathlib.Path(temporary.name)

    def write(self, **data):
        (self.folder / "pronostico.json").write_text(json.dumps({"derrota": "San Isidro → Colonia", "dia": "2027-01-03", **data}))

    def test_reads_it_whole(self):
        self.write(revisado="2027-01-01 12:30", fuentes=[{"nombre": "Windguru", "horas": ["03h 12"]}], notas=[{"titulo": "Vuelta", "texto": "De aleta"}])
        (self.folder / "ogimet-12utc.jpg").write_bytes(b"chart")
        (self.folder / "windguru-colonia-2027-01-03.jpg").write_bytes(b"wind")
        (self.folder / "windguru-copia.jpg").write_bytes(b"wind")
        forecast_id, document, images = read_forecast(self.folder, NOW)
        self.assertEqual("2027-01-03-202701011230", forecast_id)
        self.assertEqual(dt.datetime(2027, 1, 1, 15, 30, tzinfo=dt.timezone.utc), document["revisado"])
        self.assertEqual(["Windguru colonia", "Ogimet 12utc"], [image["titulo"] for image in document["capturas"]])
        self.assertEqual([b"wind", b"chart"], [images[image["id"]] for image in document["capturas"]])

    def test_without_a_time_it_was_reviewed_now(self):
        self.write(fuentes=[{"nombre": "Windguru", "horas": ["03h 12"]}])
        self.assertEqual(NOW, read_forecast(self.folder, NOW)[1]["revisado"])

    def test_empty_or_too_heavy_is_rejected(self):
        self.write()
        with self.assertRaisesRegex(ValueError, "no hay ni viento ni capturas"):
            read_forecast(self.folder, NOW)
        (self.folder / "grande.jpg").write_bytes(b"x" * (MAX_IMAGE + 1))
        with self.assertRaisesRegex(ValueError, "grande.jpg pesa"):
            read_forecast(self.folder, NOW)


class Firestore(unittest.TestCase):
    def test_titles(self):
        self.assertEqual("Windguru san isidro", image_title("windguru-san-isidro-2026-12-30-31.jpg", "2026-12-30"))
        self.assertEqual("Ogimet ar00 domingo 12utc", image_title("ogimet-ar00-domingo-12utc.jpg", "2027-01-03"))

    def test_each_value_goes_with_its_type(self):
        fields = typed({"a": "x", "b": 2, "c": [1.5], "d": b"jpg", "e": NOW.astimezone(dt.timezone.utc)})["mapValue"]["fields"]
        self.assertEqual({"stringValue": "x"}, fields["a"])
        self.assertEqual({"integerValue": "2"}, fields["b"])
        self.assertEqual({"arrayValue": {"values": [{"doubleValue": 1.5}]}}, fields["c"])
        self.assertEqual({"bytesValue": base64.b64encode(b"jpg").decode()}, fields["d"])
        self.assertEqual({"timestampValue": "2027-01-01T15:30:00Z"}, fields["e"])


if __name__ == "__main__":
    unittest.main()
