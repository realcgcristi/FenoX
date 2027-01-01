import re
import sys
import zipfile
from collections import defaultdict
from pathlib import Path
from xml.etree import ElementTree

baseline = 111_564_303
architectures = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
placeholder = re.compile(r"%([1-9]\d*\$)?([-#+ 0,(<]*)\d*(?:\.\d+)?([tT][a-zA-Z]|[a-zA-Z%])")


def apk(path):
    size = path.stat().st_size
    print(f"{path.name}: {size:,} bytes ({size - baseline:+,} vs signed 4.4)")
    libraries = defaultdict(dict)
    with zipfile.ZipFile(path) as archive:
        required = {f"lib/{arch}/libphoto.so" for arch in architectures}
        required.update(f"assets/photo.{kind}" for kind in ("model", "calibration", "labels"))
        missing = required - {entry.filename for entry in archive.infolist() if entry.file_size}
        if missing:
            raise SystemExit("Missing photo search files: " + ", ".join(sorted(missing)))
        for entry in archive.infolist():
            if entry.filename.startswith("lib/") and entry.filename.endswith(".so"):
                _, abi, name = entry.filename.split("/")
                if name in libraries[abi] or not entry.file_size:
                    raise SystemExit(f"Duplicate or empty library {entry.filename}")
                libraries[abi][name] = entry.compress_size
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
