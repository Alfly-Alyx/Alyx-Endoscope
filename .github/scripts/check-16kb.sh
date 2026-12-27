#!/usr/bin/env bash
# Vérifie que les bibliothèques natives 64 bits des APK et des bundles compilés
# sont compatibles avec les pages mémoire de 16 Ko :
#  - segments ELF LOAD alignés sur au moins 16 Ko ;
#  - dans un APK, bibliothèques non compressées placées sur une limite de 16 Ko.
# Usage : check-16kb.sh [fichier.apk|fichier.aab ...]
#         (par défaut, tout ce qui se trouve dans app/build/outputs)
set -euo pipefail

if [ "$#" -gt 0 ]; then
  packages=("$@")
else
  mapfile -t packages < <(find app/build/outputs -type f \( -name '*.apk' -o -name '*.aab' \) | sort)
fi
if [ "${#packages[@]}" -eq 0 ]; then
  echo "::error::Aucun APK ni bundle à vérifier."
  exit 1
fi

python3 - "${packages[@]}" <<'PY'
import struct
import sys
import zipfile

PAGE = 16384
PT_LOAD = 1
errors = 0

for package in sys.argv[1:]:
    print(package)
    checked = 0
    with zipfile.ZipFile(package) as archive, open(package, "rb") as raw:
        for info in archive.infolist():
            name = info.filename
            if not name.endswith(".so") or not ("/arm64-v8a/" in name or "/x86_64/" in name):
                continue
            checked += 1
            elf = archive.read(info)
            if elf[:4] != b"\x7fELF" or elf[4] != 2:
                print(f"::error::{name} : fichier ELF 64 bits attendu")
                errors += 1
                continue
            phoff = struct.unpack_from("<Q", elf, 32)[0]
            phentsize, phnum = struct.unpack_from("<HH", elf, 54)
            aligns = []
            for i in range(phnum):
                base = phoff + i * phentsize
                if struct.unpack_from("<I", elf, base)[0] == PT_LOAD:
                    aligns.append(struct.unpack_from("<Q", elf, base + 48)[0])
            problems = []
            if not aligns or min(aligns) < PAGE:
                problems.append("segments LOAD alignés sur moins de 16 Ko")
            if package.endswith(".apk") and info.compress_type == zipfile.ZIP_STORED:
                raw.seek(info.header_offset + 26)
                name_len, extra_len = struct.unpack("<HH", raw.read(4))
                if (info.header_offset + 30 + name_len + extra_len) % PAGE:
                    problems.append("position dans l'APK non alignée sur 16 Ko")
            if problems:
                errors += 1
                print(f"::error::{name} : {', '.join(problems)}")
            else:
                print(f"  OK {name} (alignement {min(aligns)})")
    if checked == 0:
        errors += 1
        print(f"::error::{package} : aucune bibliothèque native 64 bits trouvée")

sys.exit(1 if errors else 0)
PY
