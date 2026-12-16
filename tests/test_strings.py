"""The app's translations, which Weblate writes: what would crash the app or fail its lint."""

import unittest
import xml.etree.ElementTree as ET

from dstest import REPO

RES = REPO / "Android/app/src/main/res"


def entries(folder):
    return [e for f in ("strings.xml", "plurals.xml") if (folder / f).exists() for e in ET.parse(folder / f).getroot()]


class Translations(unittest.TestCase):
    def test_every_plural_has_the_form_android_falls_back_to(self):
        # Without it getQuantityString() throws, in Vietnamese for every number
        for folder in RES.glob("values*"):
            for e in entries(folder):
                if e.tag == "plurals":
                    with self.subTest(folder.name, name=e.get("name")):
                        self.assertIn("other", [item.get("quantity") for item in e])

    def test_no_translation_outlives_its_string(self):
        names = {e.get("name") for e in entries(RES / "values")}
        for folder in RES.glob("values-*"):
            with self.subTest(folder.name):
                self.assertEqual([e.get("name") for e in entries(folder) if e.get("name") not in names], [])
