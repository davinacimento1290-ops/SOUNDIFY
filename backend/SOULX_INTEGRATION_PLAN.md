# SoulX-Singer integration assessment

Status: engineering plan only. No SoulX model is installed, no inference has run, and no audio-generation endpoint is enabled.

## Goal

Replace the Soundverse-specific generation path with a self-hosted SoulX-Singer pipeline while preserving the Android app's authenticated upload, job polling, and result playback contract where practical.

The target user experience is: upload an audio track, choose a target language, produce a translated sung vocal, remove the original vocal, and mix the generated vocal with the instrumental. This is a multi-stage audio workflow, not a single model call.

## Verified upstream facts

- Upstream project: https://github.com/Soul-AILab/SoulX-Singer
- Model card: https://huggingface.co/Soul-AILab/SoulX-Singer
- Upstream describes SoulX-Singer as singing-voice synthesis conditioned on melody (F0) or score (MIDI), with lyric editing and cross-lingual synthesis.
- Upstream separately describes SoulX-Singer-SVC as audio-to-audio singing voice conversion that preserves the source lyric and melody. SVC alone does not translate lyrics.
- Upstream setup currently documents Python 3.10, a separate download of the main model and preprocessing models, and preprocessing to create vocal separation/transcription/alignment metadata before synthesis.
- The upstream inference examples default to CUDA. The published dependency set includes PyTorch, torchaudio, NeMo, librosa, and other large audio/ML packages.
- The upstream README warns that automatically generated lyric/note alignment can be inaccurate and recommends manual MIDI-editor correction for best synthesis quality.
- The model repository declares Apache-2.0. Re-check the exact licenses of every downloaded checkpoint, preprocessing model, dataset, and any third-party component before redistribution or commercial use.

## Proposed service architecture

1. Keep FastAPI as the public application API. It handles authentication, upload validation, per-user job ownership, status, and result delivery.
2. Introduce a provider-neutral job interface (submit/status/result) so the Android client does not depend on Soundverse-specific endpoints or provider fields.
3. Run a separate GPU worker for SoulX-Singer. Do not load the model inside the small web API process.
4. Pipeline stages:
   - Validate and normalize the uploaded audio.
   - Separate vocals and instrumental using the upstream-supported preprocessing workflow.
   - Transcribe lyrics and estimate F0 / notes and timing.
   - Translate lyrics into the requested language.
   - Align translated syllables to the available notes/timing; expose a correction stage if alignment confidence is low.
   - Run SoulX-Singer synthesis using the supported conditioning inputs and a properly licensed/authorized voice reference.
   - Mix the generated vocal with the instrumental, loudness-check, and export the final audio.
5. Store temporary source and intermediate files with per-job isolation and automatic cleanup. Store final results behind authenticated, expiring download URLs.
6. Add worker health checks, bounded queue length, job timeouts, cancellation, retry policy, resource limits, and persistent job state before enabling public use.

## Important constraints and blockers

- This repository's current `POST /v1/translations` implementation is Soundverse-specific: it uploads to Soundverse, calls `/v1/song-translations`, and polls Soundverse generation IDs. It cannot simply be pointed at SoulX-Singer.
- The current Android `SoundverseActivity` and `SoundifyApiClient` use that existing contract and screen wording. They need a provider-neutral contract and UI copy before the replacement is complete.
- The current Railway service configuration has no confirmed GPU worker. A CPU-only small web instance is not a realistic production inference target for this model.
- Hugging Face Spaces' public demo is a demonstration, not a stable, guaranteed free production API or an SLA-backed backend. GPU availability and quotas can change; do not make the app depend on an undocumented demo endpoint.
- A genuinely free, always-available GPU execution route has not been verified. Do not enable paid hardware, paid inference, or usage-based APIs without explicit adult review.
- The Android app must not receive model-provider secrets or privileged worker credentials.

## Safe implementation sequence

1. Keep Soundverse disabled and preserve the existing branch boundaries.
2. Build and test a provider-neutral backend job contract using mocked worker results only.
3. Implement a separate SoulX worker adapter against the upstream inference scripts and documented input/output files.
4. Validate the worker on a permitted GPU environment using test audio that the operator has rights to process.
5. Measure model download size, VRAM/RAM use, cold-start time, processing time, and output quality.
6. Only after those checks, connect the real worker to the backend queue and update the Android client.
7. Run backend tests, Android CI, and an actual device test. Do not describe the integration as complete before all three pass.

## Current status

- Repository inspection completed on `feature/ai-language`.
- This document records the integration assessment and implementation gates.
- No application code was changed by this assessment.
- No model was downloaded or executed.
- No deployment, GPU allocation, paid service, or audio generation was started.
