"""Build the Android shopping center asset from public GeoSampa GeoJSON exports."""

import argparse
from datetime import date
import json
import math
from pathlib import Path
import re
import unicodedata

from shapely.geometry import shape


WFS = (
    "https://wfs.geosampa.prefeitura.sp.gov.br/geoserver/geoportal/wfs"
    "?service=WFS&version=2.0.0&request=GetFeature&typeNames=geoportal%3A{name}"
    "&outputFormat=application%2Fjson&srsName=EPSG%3A4326&count=200"
)
LICENSE_URL = "https://prefeitura.sp.gov.br/web/licenciamento/w/licen%C3%A7a-para-uso-de-dados-do-geosampa"
MALL_METADATA_URL = (
    "https://metadados.geosampa.prefeitura.sp.gov.br/geonetwork/srv/api/records/"
    "247ecb5a-c6ba-4fa4-9eeb-9c1429776b05"
)


def normalize(name):
    decomposed = unicodedata.normalize("NFD", name)
    plain = "".join(letter for letter in decomposed if not unicodedata.category(letter).startswith("M"))
    return re.sub(r"[^a-z0-9]+", " ", plain.lower()).strip()


def features(collection):
    rows = collection.get("features")
    if collection.get("type") != "FeatureCollection" or not isinstance(rows, list) or not rows:
        raise ValueError("Expected a nonempty GeoJSON FeatureCollection")
    expected = collection.get("numberMatched")
    if isinstance(expected, int) and expected != len(rows):
        raise ValueError("Incomplete WFS export; download all matching features")
    crs = collection.get("crs")
    if crs is not None:
        reference = crs.get("properties", {}).get("name")
        if reference not in {"EPSG:4326", "urn:ogc:def:crs:EPSG::4326", "urn:ogc:def:crs:OGC:1.3:CRS84"}:
            raise ValueError("Expected WGS84 longitude/latitude GeoJSON")
    return rows


def read_feature(feature, name_field):
    raw_name = feature.get("properties", {}).get(name_field)
    name = normalize(raw_name) if isinstance(raw_name, str) else ""
    if not name:
        raise ValueError(f"Missing feature name in {name_field}")
    geometry = feature.get("geometry") or {}
    kind, coordinates = geometry.get("type"), geometry.get("coordinates")
    if kind not in {"Polygon", "MultiPolygon"} or not coordinates:
        raise ValueError(f"Expected Polygon or MultiPolygon for {name}")
    polygons = [coordinates] if kind == "Polygon" else coordinates
    for polygon in polygons:
        if not polygon:
            raise ValueError(f"Empty polygon for {name}")
        for ring in polygon:
            if len(ring) < 4 or ring[0] != ring[-1]:
                raise ValueError(f"Expected a closed ring for {name}")
            for position in ring:
                if (len(position) != 2
                        or any(type(value) not in (int, float) or not math.isfinite(value) for value in position)
                        or not -180 <= position[0] <= 180 or not -90 <= position[1] <= 90):
                    raise ValueError(f"Invalid WGS84 position for {name}")
    return name, polygons, shape(geometry)


def valid_polygon(geometry):
    return not geometry.is_empty and geometry.is_valid and geometry.area > 0


def unique_district(districts, invalid_envelopes, mall):
    # A malformed boundary cannot prove coverage or rule out overlap inside its envelope.
    if any(envelope.relate_pattern(mall, "2********") for envelope in invalid_envelopes):
        return None
    overlap = None
    for name, geometry in districts:
        # A shared boundary has no two-dimensional interior overlap.
        if not geometry.intersects(mall) or not geometry.relate_pattern(mall, "2********"):
            continue
        if overlap is not None:
            return None
        overlap = (name, geometry)
    if overlap is not None and overlap[1].covers(mall):
        return overlap[0]
    return None


def build_catalog(malls, districts, retrieved_on):
    district_geometries = []
    invalid_envelopes = []
    for row in features(districts):
        name, _, geometry = read_feature(row, "nm_distrito_municipal")
        if not valid_polygon(geometry):
            invalid_envelopes.append(geometry.envelope)
        elif not any(name == previous and geometry.equals(other) for previous, other in district_geometries):
            district_geometries.append((name, geometry))

    entries = []
    mall_rows = features(malls)
    for row in mall_rows:
        name, polygons, geometry = read_feature(row, "nm_shopping_center")
        if not valid_polygon(geometry):
            raise ValueError(f"Invalid polygon geometry for {name}")
        district = unique_district(district_geometries, invalid_envelopes, geometry)
        entries.append({"name": name, "district": district, "polygons": polygons})
    entries.sort(key=lambda entry: (entry["name"], entry["district"] or "", entry["polygons"]))
    mall_dates = {date.fromisoformat(row["properties"]["dt_carga"][:10]).isoformat() for row in mall_rows}
    return {
        "schemaVersion": 1,
        "provenance": {
            "attribution": "Prefeitura do Município de São Paulo – SMUL / Geoinfo; fonte de shoppings: Abrasce",
            "license": "CC-BY-SA-4.0",
            "licenseUrl": LICENSE_URL,
            "retrievedOn": date.fromisoformat(retrieved_on).isoformat(),
            "shoppingCentersMetadataUrl": MALL_METADATA_URL,
            "shoppingCentersUrl": WFS.format(name="equipamento_shopping_center"),
            "shoppingCentersLoadDates": sorted(mall_dates),
            "districtsUrl": WFS.format(name="distrito_municipal"),
            "invalidDistrictGeometryCount": len(invalid_envelopes),
        },
        "features": entries,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("shopping_centers", type=Path)
    parser.add_argument("districts", type=Path)
    parser.add_argument("--retrieved-on", required=True, help="Snapshot retrieval date (YYYY-MM-DD)")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    malls = json.loads(args.shopping_centers.read_text(encoding="utf-8-sig"))
    districts = json.loads(args.districts.read_text(encoding="utf-8-sig"))
    catalog = build_catalog(malls, districts, args.retrieved_on)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    encoded = json.dumps(catalog, ensure_ascii=False, separators=(",", ":")) + "\n"
    args.output.write_bytes(encoded.encode("utf-8"))
    resolved = sum(entry["district"] is not None for entry in catalog["features"])
    print(f"{len(catalog['features'])} shopping centers, {resolved} with a confirmed district")


if __name__ == "__main__":
    main()
