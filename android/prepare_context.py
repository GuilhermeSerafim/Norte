"""Build the municipal boundary and local SSP counts from public snapshots."""
import csv
import struct
import json
import sys
from collections import defaultdict
from pathlib import Path


def prepare(source, output):
    police = json.loads((source / "ssp-vehicles.json").read_text(encoding="utf-8"))
    # Robberies, thefts and records without a declared hour.
    points = defaultdict(lambda: [0, 0, 0])
    for cell in police["cells"]:
        row = points[cell["latitude"], cell["longitude"]]
        category = cell["category"].casefold()
        if category not in ("roubo", "furto"):
            continue
        row[0 if category == "roubo" else 1] += cell["count"]
        if not cell["timeWindow"].isdecimal():
            row[2] += cell["count"]
    output.mkdir(parents=True, exist_ok=True)
    boundary = json.loads((source / "sao-paulo-limite.geojson").read_bytes())
    rings = []
    for feature in boundary["features"]:
        geometry = feature["geometry"]
        polygons = [geometry["coordinates"]] if geometry["type"] == "Polygon" else geometry["coordinates"]
        for polygon in polygons:
            rings.extend(polygon)
    with (output / "boundary.bin").open("wb") as stream:
        stream.write(struct.pack(">I", len(rings)))
        for ring in rings:
            stream.write(struct.pack(">I", len(ring)))
            for lon, lat in ring:
                stream.write(struct.pack(">dd", lon, lat))
    with (output / "counts.bin").open("wb") as stream:
        stream.write(struct.pack(">I", len(points)))
        for point, counts in sorted(points.items()):
            stream.write(struct.pack(">ddiii", *point, *counts))
    with (output / "dates.tsv").open("w", encoding="utf-8", newline="") as stream:
        csv.writer(stream, delimiter="\t", lineterminator="\n").writerow(
            [police["periodStart"], police["periodEnd"]])
    for previous in ("places.bin", "places.tsv", "counts.tsv"):
        (output / previous).unlink(missing_ok=True)


if __name__ == "__main__":
    prepare(Path(sys.argv[1]), Path(sys.argv[2]))
