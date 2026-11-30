"""Dedicated process for executing queued SoulX-Singer-SVC jobs.

Run from backend/: PYTHONPATH=. python -m app.soulx_worker
"""
from __future__ import annotations

import argparse
import os
import shutil
import time
from pathlib import Path

from app import soulx_queue
from app.soulx_runtime import run_voice_conversion


def process_one() -> bool:
    job = soulx_queue.claim_next()
    if job is None:
        return False

    task_id = job["task_id"]
    workspace = Path(job["workspace_path"])
    try:
        result = run_voice_conversion(
            reference_audio=Path(job["reference_path"]),
            source_audio=Path(job["source_path"]),
            workspace=workspace,
            language=os.getenv("SOULX_PREPROCESS_LANGUAGE", "English"),
            device=os.getenv("SOULX_DEVICE", "cuda"),
            timeout_seconds=max(60, int(os.getenv("SOULX_JOB_TIMEOUT_SECONDS", "7200"))),
        )
        # Keep only the final audio. Uploaded source/reference material is
        # removed after successful inference to reduce retention of user audio.
        for directory in (workspace / "prompt", workspace / "source"):
            shutil.rmtree(directory, ignore_errors=True)
        Path(job["reference_path"]).unlink(missing_ok=True)
        Path(job["source_path"]).unlink(missing_ok=True)
        soulx_queue.complete(task_id, str(result.resolve()))
    except Exception as error:
        shutil.rmtree(workspace, ignore_errors=True)
        Path(job["reference_path"]).unlink(missing_ok=True)
        Path(job["source_path"]).unlink(missing_ok=True)
        try:
            soulx_queue.fail(task_id, f"{type(error).__name__}: {error}")
        except Exception:
            # The original error is more useful than a secondary state-update error.
            raise error
    return True


def main() -> None:
    parser = argparse.ArgumentParser(description="SOUNDIFY SoulX-Singer-SVC worker")
    parser.add_argument("--once", action="store_true", help="Process at most one queued job")
    parser.add_argument("--poll-seconds", type=float, default=3.0)
    args = parser.parse_args()
    poll_seconds = max(0.5, min(args.poll_seconds, 60.0))

    while True:
        did_work = process_one()
        if args.once:
            return
        if not did_work:
            time.sleep(poll_seconds)


if __name__ == "__main__":
    main()
