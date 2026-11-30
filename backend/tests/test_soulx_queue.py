import sqlite3

from app import soulx_queue


def _database(path):
    connection = sqlite3.connect(path)
    connection.execute(
        "CREATE TABLE users(id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL,password_hash TEXT NOT NULL,created_at INTEGER NOT NULL)"
    )
    connection.execute(
        "INSERT INTO users VALUES ('user-1','one@example.com','hash',1)"
    )
    connection.commit()
    connection.close()


def test_soulx_queue_persists_and_claims_jobs_atomically(tmp_path, monkeypatch):
    database = tmp_path / "soundify.sqlite3"
    _database(database)
    monkeypatch.setenv("DATABASE_PATH", str(database))

    soulx_queue.enqueue(
        task_id="sx_test_1",
        user_id="user-1",
        reference_path=str(tmp_path / "reference.wav"),
        source_path=str(tmp_path / "source.wav"),
        workspace_path=str(tmp_path / "workspace"),
    )

    assert soulx_queue.count_active("user-1") == 1
    assert soulx_queue.claim_next()["task_id"] == "sx_test_1"
    assert soulx_queue.claim_next() is None
    assert soulx_queue.count_active("user-1") == 1

    soulx_queue.complete("sx_test_1", str(tmp_path / "generated.wav"))
    job = soulx_queue.get_owned("sx_test_1", "user-1")
    assert job["status"] == "completed"
    assert job["result_path"].endswith("generated.wav")
    assert soulx_queue.count_active("user-1") == 0


def test_soulx_queue_isolates_jobs_by_account(tmp_path, monkeypatch):
    database = tmp_path / "soundify.sqlite3"
    _database(database)
    monkeypatch.setenv("DATABASE_PATH", str(database))
    soulx_queue.enqueue(
        task_id="sx_private",
        user_id="user-1",
        reference_path="reference.wav",
        source_path="source.wav",
        workspace_path="workspace",
    )

    assert soulx_queue.get_owned("sx_private", "another-user") is None
    assert soulx_queue.get_owned("sx_private", "user-1")["status"] == "queued"


def test_soulx_queue_records_failure_and_releases_active_slot(tmp_path, monkeypatch):
    database = tmp_path / "soundify.sqlite3"
    _database(database)
    monkeypatch.setenv("DATABASE_PATH", str(database))
    soulx_queue.enqueue(
        task_id="sx_failed",
        user_id="user-1",
        reference_path="reference.wav",
        source_path="source.wav",
        workspace_path="workspace",
    )
    soulx_queue.claim_next()
    soulx_queue.fail("sx_failed", "CUDA unavailable")

    job = soulx_queue.get_owned("sx_failed", "user-1")
    assert job["status"] == "failed"
    assert job["error_message"] == "CUDA unavailable"
    assert soulx_queue.count_active("user-1") == 0


def test_soulx_queue_enforces_active_limit_inside_transaction(tmp_path, monkeypatch):
    import pytest
    from app.soulx_queue import ActiveJobLimitExceeded

    database = tmp_path / "soundify.sqlite3"
    _database(database)
    monkeypatch.setenv("DATABASE_PATH", str(database))
    soulx_queue.enqueue(
        task_id="sx_first",
        user_id="user-1",
        reference_path="ref-1.wav",
        source_path="src-1.wav",
        workspace_path="job-1",
        max_active=1,
    )

    with pytest.raises(ActiveJobLimitExceeded):
        soulx_queue.enqueue(
            task_id="sx_second",
            user_id="user-1",
            reference_path="ref-2.wav",
            source_path="src-2.wav",
            workspace_path="job-2",
            max_active=1,
        )
    assert soulx_queue.count_active("user-1") == 1


def test_soulx_queue_enforces_hourly_limit_transactionally(tmp_path, monkeypatch):
    import pytest
    from app.soulx_queue import GenerationRateLimitExceeded

    database = tmp_path / "soundify.sqlite3"
    _database(database)
    monkeypatch.setenv("DATABASE_PATH", str(database))
    soulx_queue.enqueue(
        task_id="sx_hour_1",
        user_id="user-1",
        reference_path="ref.wav",
        source_path="src.wav",
        workspace_path="job",
        max_active=2,
        max_per_hour=1,
    )

    with pytest.raises(GenerationRateLimitExceeded):
        soulx_queue.enqueue(
            task_id="sx_hour_2",
            user_id="user-1",
            reference_path="ref2.wav",
            source_path="src2.wav",
            workspace_path="job2",
            max_active=2,
            max_per_hour=1,
        )
