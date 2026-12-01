import unittest

from import_official_malls import build_catalog


def box(x0, y0, x1, y1):
    return [[x0, y0], [x1, y0], [x1, y1], [x0, y1], [x0, y0]]


def feature(field, name, rings, geometry_type="Polygon"):
    return {
        "type": "Feature",
        "properties": {field: name, "dt_carga": "2026-05-29Z"},
        "geometry": {"type": geometry_type, "coordinates": rings},
    }


def collection(*features):
    return {"type": "FeatureCollection", "features": list(features)}


def district(name, *rings):
    return feature("nm_distrito_municipal", name, list(rings))


def mall(rings, geometry_type="Polygon"):
    return feature("nm_shopping_center", "Shopping São Cristóvão", rings, geometry_type)


class OfficialMallImportTest(unittest.TestCase):
    def build(self, source, *districts):
        return build_catalog(collection(source), collection(*districts), "2026-11-30")

    def test_preserves_multipolygon_holes_and_entire_district_coverage(self):
        polygons = [[box(0, 0, 5, 5), box(1, 1, 2, 2)], [box(5, 6, 10, 10)]]
        catalog = self.build(
            mall(polygons, "MultiPolygon"),
            district("São Miguel", box(0, 0, 10, 10)),
            district("Vizinho", box(10, 0, 15, 10)),
        )
        self.assertEqual(1, catalog["schemaVersion"])
        self.assertEqual("CC-BY-SA-4.0", catalog["provenance"]["license"])
        self.assertEqual("2026-11-30", catalog["provenance"]["retrievedOn"])
        self.assertEqual(
            [{"name": "shopping sao cristovao", "district": "sao miguel", "polygons": polygons}],
            catalog["features"],
        )

    def test_a_centroid_in_one_district_does_not_resolve_a_crossing(self):
        source = mall([box(1, 1, 6, 2)])
        districts = [district("Oeste", box(0, 0, 5, 5)), district("Leste", box(5, 0, 10, 5))]
        self.assertIsNone(self.build(source, *districts)["features"][0]["district"])

    def test_district_hole_does_not_count_as_coverage(self):
        source = mall([box(2, 2, 3, 3)])
        donut = district("Norte", box(0, 0, 6, 6), box(1, 1, 4, 4))
        self.assertIsNone(self.build(source, donut)["features"][0]["district"])

    def test_second_district_intersecting_mall_interior_is_ambiguous(self):
        source = mall([box(2, 2, 4, 4)])
        covering = district("Norte", box(0, 0, 8, 8))
        overlapping = district("Sul", box(3, 3, 10, 10))
        self.assertIsNone(self.build(source, covering, overlapping)["features"][0]["district"])

    def test_identical_district_interiors_require_the_same_identity(self):
        source = mall([box(2, 2, 4, 4)])
        a = district("São Miguel", box(0, 0, 8, 8))
        same_name = district("Sao Miguel", box(0, 0, 8, 8))
        different_name = district("Vila Nova", box(0, 0, 8, 8))
        self.assertEqual("sao miguel", self.build(source, a, same_name)["features"][0]["district"])
        self.assertIsNone(self.build(source, a, different_name)["features"][0]["district"])

    def test_invalid_polygon_is_an_import_error(self):
        crossing_ring = [[0, 0], [2, 2], [2, 0], [0, 2], [0, 0]]
        with self.assertRaisesRegex(ValueError, "Invalid polygon geometry"):
            self.build(mall([crossing_ring]), district("Norte", box(0, 0, 8, 8)))

    def test_invalid_district_prevents_assignments_only_in_its_possible_extent(self):
        malformed = [[2, 2], [6, 6], [6, 2], [2, 6], [2, 2]]
        districts = (district("Norte", box(0, 0, 8, 8)), district("Inválido", malformed))
        self.assertIsNone(self.build(mall([box(3, 3, 4, 4)]), *districts)["features"][0]["district"])
        self.assertEqual("norte", self.build(mall([box(0, 0, 1, 1)]), *districts)["features"][0]["district"])

    def test_homonymous_malls_keep_separate_polygons(self):
        venues = collection(mall([box(1, 1, 2, 2)]), mall([box(3, 3, 4, 4)]))
        districts = collection(district("Norte", box(0, 0, 8, 8)))
        entries = build_catalog(venues, districts, "2026-11-30")["features"]
        self.assertEqual(["shopping sao cristovao"] * 2, [entry["name"] for entry in entries])
        self.assertNotEqual(entries[0]["polygons"], entries[1]["polygons"])

    def test_incomplete_wfs_response_is_an_import_error(self):
        truncated = dict(collection(mall([box(2, 2, 4, 4)])), numberMatched=2)
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            build_catalog(truncated, collection(district("Norte", box(0, 0, 8, 8))), "2026-11-30")


if __name__ == "__main__":
    unittest.main()
