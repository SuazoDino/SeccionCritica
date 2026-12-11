import sqlite3
from contextlib import closing, contextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Callable

from .schemas import AnalyzeResponse, ReviewDecision, ReviewRecord


class ReviewStore:
    def __init__(self, path: Path):
        self.path = path

    @contextmanager
    def _connect(self):
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with closing(sqlite3.connect(self.path, timeout=5)) as connection, connection:
            connection.row_factory = sqlite3.Row
            connection.execute("PRAGMA foreign_keys = ON")
            connection.execute("""
                CREATE TABLE IF NOT EXISTS analysis_review (
                    analysis_id TEXT PRIMARY KEY,
                    run_id TEXT,
                    status TEXT NOT NULL DEFAULT 'pending',
                    notes TEXT NOT NULL DEFAULT '',
                    reviewed_at TEXT,
                    mlflow_sync TEXT NOT NULL
                )
            """)
            connection.execute("""
                CREATE TABLE IF NOT EXISTS review_event (
                    id INTEGER PRIMARY KEY,
                    analysis_id TEXT NOT NULL REFERENCES analysis_review(analysis_id),
                    status TEXT NOT NULL,
                    notes TEXT NOT NULL,
                    reviewed_at TEXT NOT NULL
                )
            """)
            connection.execute("""
                CREATE TABLE IF NOT EXISTS analysis_report (
                    analysis_id TEXT PRIMARY KEY REFERENCES analysis_review(analysis_id),
                    report_json TEXT NOT NULL
                )
            """)
            yield connection

    def register(self, report: AnalyzeResponse):
        with self._connect() as db:
            db.execute(
                "INSERT INTO analysis_review (analysis_id, run_id, mlflow_sync) VALUES (?, ?, ?)",
                (report.analysis_id, report.run_id, "synced" if report.run_id else "not_linked"),
            )
            db.execute(
                "INSERT INTO analysis_report (analysis_id, report_json) VALUES (?, ?)",
                (report.analysis_id, report.model_dump_json()),
            )

    def get_report(self, analysis_id: str) -> AnalyzeResponse | None:
        with self._connect() as db:
            row = db.execute(
                """SELECT report_json, status FROM analysis_report JOIN analysis_review USING (analysis_id)
                   WHERE analysis_id = ?""",
                (analysis_id,),
            ).fetchone()
            if row is None:
                return None
            report = AnalyzeResponse.model_validate_json(row["report_json"])
            return report.model_copy(update={"review_status": row["status"]})

    @staticmethod
    def _get(db, analysis_id: str) -> ReviewRecord | None:
        row = db.execute(
            "SELECT * FROM analysis_review WHERE analysis_id = ?", (analysis_id,)
        ).fetchone()
        return ReviewRecord.model_validate(dict(row)) if row is not None else None

    def get(self, analysis_id: str) -> ReviewRecord | None:
        with self._connect() as db:
            return self._get(db, analysis_id)

    def statuses(self) -> dict[str, str]:
        if not self.path.is_file():
            return {}
        uri = self.path.resolve().as_uri() + "?mode=ro"
        with closing(sqlite3.connect(uri, uri=True, timeout=5)) as db:
            table = db.execute(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'analysis_review'"
            ).fetchone()
            return dict(db.execute("SELECT analysis_id, status FROM analysis_review")) if table else {}

    def decide(
        self, analysis_id: str, decision: ReviewDecision, sync: Callable[[ReviewRecord], bool],
    ) -> ReviewRecord | None:
        with self._connect() as db:
            db.execute("BEGIN IMMEDIATE")
            record = self._get(db, analysis_id)
            if record is None:
                return None
            if record.reviewed_at is None or (record.status, record.notes) != (decision.status, decision.notes):
                timestamp = datetime.now(timezone.utc).isoformat()
                values = (decision.status, decision.notes, timestamp, analysis_id)
                db.execute(
                    "INSERT INTO review_event (status, notes, reviewed_at, analysis_id) VALUES (?, ?, ?, ?)",
                    values,
                )
                db.execute(
                    """UPDATE analysis_review
                       SET status = ?, notes = ?, reviewed_at = ?,
                           mlflow_sync = CASE WHEN run_id IS NULL THEN 'not_linked' ELSE 'failed' END
                       WHERE analysis_id = ?""",
                    values,
                )
        # Una transacción posterior sincroniza el estado más reciente y serializa
        # la actualización de etiquetas. Una caída conserva la decisión en SQLite.
        with self._connect() as db:
            db.execute("BEGIN IMMEDIATE")
            record = self._get(db, analysis_id)
            if record.run_id and record.mlflow_sync != "synced" and sync(record):
                db.execute(
                    "UPDATE analysis_review SET mlflow_sync = 'synced' WHERE analysis_id = ?", (analysis_id,)
                )
                record.mlflow_sync = "synced"
            return record
