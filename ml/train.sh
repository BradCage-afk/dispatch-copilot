#!/usr/bin/env bash
# Regenerates the synthetic dataset and retrains the models. Requires: python3, scikit-learn, numpy,
# optional torch (neural baseline), skl2onnx + onnx (ONNX export).
set -e
cd "$(dirname "$0")"
export PYTHONHASHSEED=0
python3 generate_dataset.py --n "${N:-5000}"
python3 train.py
