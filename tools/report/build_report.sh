#!/bin/sh
# Builds the report with real page numbers: generate the docx, render it with LibreOffice, then write each
# figure/table/heading's page number into its PAGEREF field (so Word shows them without updating fields).
set -e
cd "$(dirname "$0")"
OUT="${1:-$HOME/emergency/Dispatch_Copilot_Report.docx}"
W="${TMPDIR:-/tmp}/dispatch_report_build"; mkdir -p "$W"
SO="$HOME/.local/opt/libreoffice/squashfs-root/opt/libreoffice25.8/program/soffice"
NODE_PATH="$PWD/node_modules" node report.js "$W/stage.docx"
"$SO" --headless -env:UserInstallation=file://$W/profile --convert-to pdf --outdir "$W" "$W/stage.docx" >/dev/null 2>&1
~/.local/bin/uv run -q --python 3.11 --with pymupdf python paginate.py "$W/stage.docx" "$W/stage.pdf" "$OUT"
cd "$W" && zip -qd "$OUT" '*/' 2>/dev/null || true
echo "wrote $OUT"
