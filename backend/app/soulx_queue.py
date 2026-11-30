"""Persistent SQLite queue for isolated SoulX-Singer jobs."""
from __future__ import annotations

import os
import sqlite3
import time
from pathlib import Path
from typing import Any


def _connect() -> sqlite3.Connection:
    path = Path(os.getenv("DATABASE_PATH", "/data/soundify.sqlite3"))
    path.parent.mkdir(parents=True, exist_ok=True)
    connection = sqlite3.connect(str(path), timeout=30, isolation_level=None)
    connection.row_factory = sqlite3.Row
    connection.execute("PRAGMA foreign_keys=ON")
    connection.execute("PRAGMA journal_mode=WAL")
    connection.execute(
        """
        CREATE TABLE IF NOT EXISTS soulx_jobs (
            task_id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            status TEXT NOT NULL CHECK(status IN ('queued','processing','completed','failed')),
            reference_path TEXT NOT NULL,
            source_path TEXT NOT NULL,
            workspace_path TEXT NOT NULL,
            result_path TEXT,
            error_message TEXT,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            started_at INTEGER,
            finished_at INTEGER
        )
        """
    )
    connection.execute(
        "CREATE INDEX IF NOT EXISTS soulx_jobs_user_idx ON soulx_jobs(user_id, created_at DESC)"
    )
    connection.execute(
        "CREATE INDEX IF NOT EXISTS soulx_jobs_queue_idx ON soulx_jobs(status, created_at)"
    )
    return connection


class ActiveJobLimitExceeded(RuntimeError):
    """Raised when an account already has its allowed number of active jobs."""


class GenerationRateLimitExceeded(RuntimeError):
    """Raised when an account exceeds its hourly generation allowance."""


def enqueue(*, task_id: str, user_id: str, reference_path: str,
            source_path: str, workspace_path: str, max_active: int = 1,
            max_per_hour: int = 3) -> None:
    now = int(time.time())
    connection = _connect()
    try:
        connection.execute("BEGIN IMMEDIATE")
        active = connection.execute(
            "SELECT COUNT(*) AS total FROM soulx_jobs WHERE user_id=? AND status IN ('queued','processing')",
            (user_id,),
        ).fetchone()["total"]
        if int(active) >= max(1, int(max_active)):
            connection.rollback()
            raise ActiveJobLimitExceeded("Account active-job limit reached.")
        recent = connection.execute(
            "SELECT COUNT(*) AS total FROM soulx_jobs WHERE user_id=? AND created_at>=?",
            (user_id, now - 3600),
        ).fetchone()["total"]
        if int(recent) >= max(1, int(max_per_hour)):
            connection.rollback()
            raise GenerationRateLimitExceeded("Account hourly generation limit reached.")
        connection.execute(
            """INSERT INTO soulx_jobs
               (task_id,user_id,status,reference_path,source_path,workspace_path,created_at,updated_at)
               VALUES (?,?, 'queued', ?,?,?,?,?)""",
            (task_id, user_id, reference_path, source_path, workspace_path, now, now),
        )
        connection.commit()
    except Exception:
        if connection.in_transaction:
            connection.rollback()
        raise
    finally:
        connection.close()
def get_owned(task_id: str, user_id: str) -> dict[str, Any] | None:
    connection = _connect()
    try:
        row = connection.execute(
            """SELECT task_id,status,result_path,error_message,created_at,updated_at,
                      started_at,finished_at
               FROM soulx_jobs WHERE task_id=? AND user_id=?""",
            (task_id, user_id),
        ).fetchone()
        return dict(row) if row else None
    finally:
        connection.close()


def claim_next() -> dict[str, Any] | None:
    """Atomically claim one queued task; safe with multiple worker processes."""
    connection = _connect()
    try:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute(
            """SELECT task_id,reference_path,source_path,workspace_path
               FROM soulx_jobs WHERE status='queued'
               ORDER BY created_at, task_id LIMIT 1"""
        ).fetchone()
        if row is None:
            connection.commit()
            return None
        now = int(time.time())
        updated = connection.execute(
            """UPDATE soulx_jobs SET status='processing',started_at=?,updated_at=?
               WHERE task_id=? AND status='queued'""",
            (now, now, row["task_id"]),
        ).rowcount
        connection.commit()
        return dict(row) if updated == 1 else None
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


def complete(task_id: str, result_path: str) -> None:
    now = int(time.time())
    connection = _connect()
    try:
        changed = connection.execute(
            """UPDATE soulx_jobs SET status='completed',result_path=?,error_message=NULL,
                      updated_at=?,finished_at=?
               WHERE task_id=? AND status='processing'""",
            (result_path, now, now, task_id),
        ).rowcount
        if changed != 1:
            raise RuntimeError("SoulX job is not in processing state.")
    finally:
        connection.close()


def fail(task_id: str, message: str) -> None:
    now = int(time.time())
    connection = _connect()
    try:
        changed = connection.execute(
            """UPDATE soulx_jobs SET status='failed',error_message=?,updated_at=?,finished_at=?
               WHERE task_id=? AND status='processing'""",
            (str(message)[-2000:], now, now, task_id),
        ).rowcount
        if changed != 1:
            raise RuntimeError("SoulX job is not in processing state.")
    finally:
        connection.close()

def count_active(user_id: str) -> int:
    connection = _connect()
    try:
        row = connection.execute(
            "SELECT COUNT(*) AS total FROM soulx_jobs WHERE user_id=? AND status IN ('queued','processing')",
            (user_id,),
        ).fetchone()
        return int(row["total"])
    finally:
        connection.close()
