# EdgeMesh Training, Quantization & Benchmarking Pipeline (`mlops/`)

Reproducible open-source computer vision training, post-training quantization, and experiment tracking pipeline running at ₹0 on local GPUs, Google Colab, or Kaggle T4 GPUs.

## Planned Scope (Phase 2 / 4)

- **Stack:** PyTorch + Ultralytics YOLO + MLflow + LiteRT (`TFLiteConverter` INT8 calibration).
- **Domain Vision Packs:**
  - `LOGISTICS`: Parcel damage (crushed corners, tears, wet cartons)
  - `SAFETY`: Workplace PPE compliance (hard hat, high-vis vest, harness latch)
  - `FACILITY`: Surface wear, pipe corrosion, valve leaks, seepage
- **Artifacts Produced:**
  - Reproducible FP32 vs. FP16 vs. INT8 accuracy (`mAP@50`, `mAP@50-95`), model size (MB), and on-device latency calibration reports.
  - Immutable quantized `.tflite` weights + SHA-256 checksums published to **Hugging Face Hub** and registered via `ModelRegistryService/PublishModelVersion`.

See [../../docs/adr/ADR-004-int8-quantization-and-atomic-ota.md](../../docs/adr/ADR-004-int8-quantization-and-atomic-ota.md).
