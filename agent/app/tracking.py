import json
import logging
from hashlib import sha256

from .config import Settings
from .observability import Features
from .prompts import SYSTEM_PROMPT
from .schemas import AnalyzeResponse, ReviewRecord

LOGGER = logging.getLogger(__name__)
PROMPT_SHA256 = sha256(SYSTEM_PROMPT.encode("utf-8")).hexdigest()
MOCK_VERSION = "deterministic-v1"


class Tracking:
    def __init__(self, settings: Settings):
        self.settings = settings

    def _client(self):
        from mlflow import MlflowClient

        if self.settings.mlflow_tracking_uri is not None:
            return MlflowClient(tracking_uri=str(self.settings.mlflow_tracking_uri).rstrip("/"))
        root = self.settings.mlflow_dir.resolve()
        root.mkdir(parents=True, exist_ok=True)
        return MlflowClient(tracking_uri=f"sqlite:///{(root / 'tracking.sqlite3').as_posix()}")

    def _experiment(self, client):
        name = self.settings.mlflow_experiment
        existing = client.get_experiment_by_name(name)
        if existing:
            return existing.experiment_id
        artifact_location = None
        if self.settings.mlflow_tracking_uri is None:
            artifacts = (self.settings.mlflow_dir / "artifacts").resolve()
            artifacts.mkdir(parents=True, exist_ok=True)
            artifact_location = artifacts.as_uri()
        try:
            return client.create_experiment(name, artifact_location=artifact_location)
        except Exception:
            # Otro proceso pudo crear el experimento entre la consulta y el alta.
            existing = client.get_experiment_by_name(name)
            if existing:
                return existing.experiment_id
            raise

    def _record(self, tags, params, metrics, artifact_name, artifact, status="FINISHED"):
        client = None
        run_id = None
        try:
            from mlflow.entities import Metric, Param
            from time import time

            client = self._client()
            run_id = client.create_run(self._experiment(client), tags={**tags, "recording_state": "writing"}).info.run_id
            stamp = int(time() * 1000)
            client.log_batch(
                run_id,
                params=[Param(key, str(value)) for key, value in params.items()],
                metrics=[Metric(key, value, stamp, 0) for key, value in metrics.items()],
                synchronous=True,
            )
            client.log_dict(run_id, artifact, artifact_name)
            client.set_tag(run_id, "recording_state", "recorded")
            client.set_terminated(run_id, status=status)
            return run_id
        except Exception as exc:
            LOGGER.warning("No se pudo registrar en MLflow (%s)", type(exc).__name__)
            if client and run_id:
                try:
                    client.set_tag(run_id, "recording_state", "failed")
                except Exception:
                    LOGGER.warning("No se pudo marcar el registro parcial de MLflow.")
                try:
                    client.set_terminated(run_id, status="FAILED")
                except Exception:
                    LOGGER.warning("No se pudo cerrar el run parcial de MLflow.")
            return None

    def analysis_runs(self):
        if self.settings.mlflow_tracking_uri is None and not (self.settings.mlflow_dir / "tracking.sqlite3").is_file():
            return
        client = self._client()
        experiment = client.get_experiment_by_name(self.settings.mlflow_experiment)
        if experiment is None:
            return
        token = None
        while True:
            page = client.search_runs(
                [experiment.experiment_id], "tags.kind = 'analysis' AND attributes.status != 'RUNNING'",
                max_results=500, page_token=token, order_by=["attributes.start_time DESC", "attributes.run_id ASC"],
            )
            yield from (run for run in page if run.data.tags.get("recording_state") in {None, "recorded"})
            token = page.token
            if not token:
                return

    def record_analysis(
        self, report: AnalyzeResponse, dataset_sha256: str | None = None, *,
        features: Features | None = None, timed_out: bool | None = None,
    ):
        tags = {
            "kind": "analysis",
            "analysis_id": report.analysis_id,
            "review_status": "pending",
            "termination": report.termination,
            "validation_status": report.validation_status,
        }
        if report.termination != "completed":
            tags["error_type"] = report.termination
        if timed_out is not None:
            tags["timed_out"] = str(timed_out).lower()
        params = {
            "sha": report.sha,
            "provider": report.provider,
            "model": MOCK_VERSION if report.provider == "mock" else self.settings.model,
            "prompt_sha256": PROMPT_SHA256,
        }
        if dataset_sha256:
            params["dataset_sha256"] = dataset_sha256
        metrics = {
            "latency_ms": report.latency_ms,
            "iterations": report.iterations,
            "provider_calls": report.provider_calls,
            "usage_reported_calls": report.usage_reported_calls,
            "valid_citations": report.valid_citations,
            "invalid_citations": report.invalid_citations,
            **report.token_usage,
        }
        if features is not None:
            if features.category is not None:
                tags["question_category"] = features.category
            if features.components is not None:
                tags["components"] = json.dumps(features.components)
            metrics.update({
                key: value for key, value in {
                    "question_chars": features.question_chars, "context_chars": features.context_chars,
                }.items() if value is not None
            })
        # Proyección estructural deliberada. Excluye pregunta, texto del modelo,
        # código, observaciones del revisor y mensajes de excepción.
        artifact = {
            **tags, **params, **metrics,
            "evidence": [cite.model_dump() for cite in report.evidence],
            "facts": [item.evidence_ids for item in report.facts],
            "inferences": [item.evidence_ids for item in report.inferences],
            "warning_count": len(report.warnings),
            "recommendation_count": len(report.recommendations),
        }
        return self._record(
            tags, params, metrics, "analysis.json", artifact,
            status="FINISHED" if report.termination == "completed" else "FAILED",
        )

    def record_evaluation(self, provider: str, dataset_sha256: str, metrics: dict, artifact: dict):
        params = {
            "dataset_sha256": dataset_sha256,
            "prompt_sha256": PROMPT_SHA256,
            "provider": provider,
            "model": MOCK_VERSION if provider == "mock" else self.settings.model,
        }
        return self._record(
            {"kind": "evaluation", "semantic_quality": "pending"}, params, metrics,
            "evaluation.json", artifact,
        )

    def record_monitoring(self, kind: str, source: str, params: dict, metrics: dict, artifact: dict):
        return self._record(
            {"kind": kind, "source": source}, params,
            {key: value for key, value in metrics.items() if value is not None},
            f"{kind}.json", artifact,
        )

    def sync_review(self, record: ReviewRecord) -> bool:
        try:
            client = self._client()
            client.set_tag(record.run_id, "review_status", record.status)
            client.set_tag(record.run_id, "reviewed_at", record.reviewed_at.isoformat())
            return True
        except Exception as exc:
            LOGGER.warning("No se pudo sincronizar la revisión con MLflow (%s)", type(exc).__name__)
            return False
