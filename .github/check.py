import hashlib
import lzma
import re
import sys
import zipfile
from collections import defaultdict
from pathlib import Path
from xml.etree import ElementTree

baseline = 111_564_303
architectures = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
placeholder = re.compile(r"%([1-9]\d*\$)?([-#+ 0,(<]*)\d*(?:\.\d+)?([tT][a-zA-Z]|[a-zA-Z%])")


def assets(archive):
    def read(name):
        return archive.read("assets/" + name)

    packs = {row[0]: row[-2:] for row in (line.split("\t") for line in read("tessdata/catalog.tsv").decode().splitlines())}
    for code in ("eng", "ron"):
        data = lzma.decompress(read(f"tessdata/{code}.traineddata.xz"))
        if [str(len(data)), hashlib.sha256(data).hexdigest()] != packs[code]:
            raise SystemExit(f"Damaged {code} OCR pack")
    words = read("words.bin.xz")
    if hashlib.sha256(words).hexdigest() != "6b2c701e60da9a92e8f6187441837486105c95006a1747b0bf64b717b5006dac":
        raise SystemExit("Unexpected search vocabulary")
    sounds = [file for file in archive.infolist() if file.filename.endswith(".flac")]
    if len(sounds) < 17 or any(file.compress_type or not archive.read(file).startswith(b"fLaC") for file in sounds):
        raise SystemExit("Missing or compressed console audio")
    if hashlib.sha256(read("photo.model")).hexdigest() != "4435e68d0cf8b8699001691628a5f4220832e92b5a7c2f6469688b003e58f144":
        raise SystemExit("Unexpected MobileNet model")
    if hashlib.sha256(read("photo.labels")).hexdigest() != "b8aaeb5630c62626a7d124a05c0e14230a7ffdd2136a31d0190a4fb71c1d82f1":
        raise SystemExit("Unexpected photo labels")


def apk(path):
    size = path.stat().st_size
    print(f"{path.name}: {size:,} bytes ({size - baseline:+,} vs signed 4.4)")
    libraries = defaultdict(dict)
    groups = defaultdict(int)
    with zipfile.ZipFile(path) as archive:
        assets(archive)
        required = {f"lib/{arch}/libphoto.so" for arch in architectures}
        required.update(f"assets/photo.{kind}" for kind in ("model", "labels"))
        missing = required - {entry.filename for entry in archive.infolist() if entry.file_size}
        if missing:
            raise SystemExit("Missing photo search files: " + ", ".join(sorted(missing)))
        for entry in archive.infolist():
            name = entry.filename
            group = next((key for key, prefix in (
                ("libraries", "lib/"), ("ocr", "assets/tessdata/"), ("images", "assets/photo."),
                ("vocabulary", "assets/words."), ("assets", "assets/"), ("code", "classes"),
                ("resources", "res/"), ("resources", "resources.arsc"),
            ) if name.startswith(prefix)), "other")
            groups["audio" if name.endswith((".flac", ".ogg")) else group] += entry.compress_size
            if entry.filename.startswith("lib/") and entry.filename.endswith(".so"):
                _, abi, name = entry.filename.split("/")
                if name in libraries[abi] or not entry.file_size:
                    raise SystemExit(f"Duplicate or empty library {entry.filename}")
                libraries[abi][name] = entry.compress_size
    groups["packaging"] = size - sum(groups.values())
    for name, count in sorted(groups.items(), key=lambda item: -item[1]):
        print(f"{name}: {count:,} bytes")
    for abi, entries in sorted(libraries.items()):
        print(f"{abi}: {len(entries)} libraries, {sum(entries.values()):,} bytes")
    if set(libraries) != architectures:
        raise SystemExit(f"Expected {sorted(architectures)}, got {sorted(libraries)}")
    if len({frozenset(entries) for entries in libraries.values()}) != 1:
        raise SystemExit("Native library sets differ across architectures")
    if size > baseline:
        raise SystemExit(f"Universal APK exceeds the 4.4 size by {size - baseline:,} bytes")


def parameters(element):
    fields = set()
    index = last = 0
    for match in placeholder.finditer("".join(element.itertext())):
        number, flags, kind = match.groups()
        if kind in ("%", "n"):
            continue
        if number:
            last = int(number[:-1])
        elif "<" not in flags:
            index += 1
            last = index
        fields.add((last, kind if len(kind) > 1 else kind.lower()))
    return fields


def catalog(directory):
    values = {}
    for path in sorted(directory.glob("*.xml")):
        for item in ElementTree.parse(path).getroot():
            if item.tag not in ("string", "plurals", "string-array") or item.get("translatable") == "false":
                continue
            key = (item.tag, item.attrib["name"])
            if key in values:
                raise SystemExit(f"{path}: duplicate {key[1]}")
            if item.tag == "string":
                values[key] = {"other": parameters(item)}
            else:
                values[key] = {node.get("quantity", i): parameters(node) for i, node in enumerate(item)}
                if item.tag == "plurals" and "other" not in values[key]:
                    raise SystemExit(f"{path}: {key[1]} has no other quantity")
    return values


def translations():
    root = Path("app/src/main/res")
    base = catalog(root / "values")
    locales = {path.name[7:]: catalog(path) for path in root.glob("values-*")
               if re.fullmatch(r"values-(?:[a-z]{2,3}(?:-r[A-Z]{2})?|b\+[a-zA-Z+]+)", path.name)}
    missing = defaultdict(list)
    errors = []
    for locale in ElementTree.parse(root / "xml/locales_config.xml").getroot():
        tag = locale.attrib["{http://schemas.android.com/apk/res/android}name"]
        language, *parts = tag.split("-")
        language = {"id": "in", "he": "iw", "fil": "tl"}.get(language, language)
        candidates = [language, "b+" + tag.replace("-", "+")]
        if parts:
            candidates.append(language + "-r" + parts[-1])
        if language != "en" and not any(locales.get(key) for key in candidates):
            errors.append(f"{tag}: no translation resources")
    for locale, values in sorted(locales.items()):
        language = locale.split("+")[1] if locale.startswith("b+") else locale.split("-r")[0]
        fallback = base if language == "en" else locales.get(language, {})
        for key in base.keys() - values.keys() - fallback.keys():
            missing[key[1]].append(locale)
        for key, forms in values.items():
            if key not in base:
                errors.append(f"{locale}: unknown {key[1]}")
                continue
            expected = base[key]
            if key[0] == "string-array" and len(forms) != len(expected):
                errors.append(f"{locale}: {key[1]} has a different number of items")
            for form, args in forms.items():
                reference = expected.get(form, expected.get("other"))
                if args != reference:
                    errors.append(f"{locale}: {key[1]}[{form}] uses {args}, expected {reference}")
    grouped = defaultdict(list)
    for name, languages in missing.items():
        grouped[tuple(languages)].append(name)
    for languages, keys in grouped.items():
        where = ", ".join(languages) if len(languages) <= 6 else f"{len(languages)} locales"
        print(f"::warning::{where} use fallback for {len(keys)} keys, including {', '.join(sorted(keys)[:8])}")
    print(f"Compared {len(base)} resources across {len(locales)} locales.")
    if not locales or not base:
        raise SystemExit("Missing translation resources")
    if errors:
        raise SystemExit("\n".join(errors))


if __name__ == "__main__":
    if len(sys.argv) > 1:
        apk(Path(sys.argv[1]))
    else:
        translations()
