#!/usr/bin/env bash
# Wake word ke liye offline Vosk model download karta hai (~36 MB)
set -euo pipefail
cd "$(dirname "$0")"
M=vosk-model-small-en-in-0.4
D=app/src/main/assets/model
T=$(mktemp -d)
curl -fL --retry 3 -o "$T/m.zip" "https://alphacephei.com/vosk/models/$M.zip"
unzip -q "$T/m.zip" -d "$T"
rm -rf "$D"; mkdir -p "$(dirname "$D")"
mv "$T/$M" "$D"
echo "$M" > "$D/uuid"
# Font: Plus Jakarta Sans (OFL). Na mile to phone ka apna font chalega.
curl -fsL --retry 2 -o app/src/main/assets/jakarta.ttf "https://raw.githubusercontent.com/google/fonts/main/ofl/plusjakartasans/PlusJakartaSans%5Bwght%5D.ttf" || rm -f app/src/main/assets/jakarta.ttf
ls -l app/src/main/assets
