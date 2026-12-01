#!/usr/bin/env bash
# Downloads the in-browser speech recognition used for voice input in browsers without a speech service (Brave,
# Firefox, Chromium): transformers.js (Apache-2.0), ONNX Runtime Web (MIT) and a quantized Whisper model (Apache-2.0).
# Everything lands in ./data/asr (git-ignored) and is served by the app at /asr/**, so after this one download voice
# input works offline and audio never leaves the user's computer.
#
#   tools/get-speech-model.sh          # whisper-base, about 77 MB (default)
#   tools/get-speech-model.sh small    # whisper-small, about 250 MB, more accurate for Hindi and Kannada
set -euo pipefail
cd "$(dirname "$0")/.."
SIZE="${1:-base}"
TJS=4.3.2
ORT=1.31.0-dev.20260914-8d85527a0
MODEL="onnx-community/whisper-$SIZE"
OUT=data/asr
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
mkdir -p "$OUT/lib" "$OUT/models/$MODEL/onnx"

fetch() { echo "  $2"; curl -fsSL --retry 3 -o "$2" "$1"; }

echo "Libraries"
fetch "https://registry.npmjs.org/@huggingface/transformers/-/transformers-$TJS.tgz" "$TMP/tjs.tgz"
fetch "https://registry.npmjs.org/onnxruntime-web/-/onnxruntime-web-$ORT.tgz" "$TMP/ort.tgz"
mkdir -p "$TMP/tjs" "$TMP/ort"
tar -xzf "$TMP/tjs.tgz" -C "$TMP/tjs"
tar -xzf "$TMP/ort.tgz" -C "$TMP/ort"
cp "$TMP/tjs/package/dist/transformers.min.js" "$OUT/lib/"   # self-contained build: bundles ONNX Runtime, works in a worker
cp "$TMP/ort/package/dist/"ort-wasm-simd-threaded.jsep.{mjs,wasm} "$OUT/lib/"
cp "$TMP/ort/package/dist/"ort-wasm-simd-threaded.{mjs,wasm} "$OUT/lib/"
cp "$TMP/ort/package/dist/"ort-wasm-simd-threaded.asyncify.{mjs,wasm} "$OUT/lib/"   # the variant the bundled build loads
cp "$TMP/tjs/package/LICENSE" "$OUT/lib/LICENSE-transformers.txt"
cp "$TMP/ort/package/README.md" "$OUT/lib/README-onnxruntime-web.md" 2>/dev/null || true

echo "Model $MODEL"
HF="https://huggingface.co/$MODEL/resolve/main"
for f in config.json generation_config.json preprocessor_config.json tokenizer.json tokenizer_config.json; do
  fetch "$HF/$f" "$OUT/models/$MODEL/$f"
done
for f in encoder_model_quantized.onnx decoder_model_merged_quantized.onnx; do
  fetch "$HF/onnx/$f" "$OUT/models/$MODEL/onnx/$f"
done
echo "$MODEL" > "$OUT/model.txt"
du -sh "$OUT"
echo "Done. Restart is not needed: open Settings → Voice input → Built-in Whisper."
