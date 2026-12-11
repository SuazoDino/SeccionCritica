"""Ejecuta una evaluación operacional sin calificar respuestas semánticas."""

import argparse
import asyncio
import json
from collections import Counter
from hashlib import sha256
from pathlib import Path
from statistics import median
from typing import Annotated, Literal

import httpx
from pydantic import Field, StringConstraints, model_validator

from .config import Settings
from .main import create_app
from .schemas import AnalyzeResponse, InputModel, Line, PathArg, Question
from .tracking import Tracking

SHA = Annotated[str, StringConstraints(pattern=r"^[a-f0-9]{40}$")]


class DatasetCitation(InputModel):
    path: PathArg
    start_line: Line
    end_line: Line

    @model_validator(mode="after")
    def ordered_range(self):
        if self.end_line < self.start_line:
            raise ValueError("El rango de evidencia está invertido.")
        return self


class EvaluationCase(InputModel):
    id: Annotated[str, StringConstraints(pattern=r"^[a-zA-Z0-9_-]{1,40}$")]
    category: Annotated[str, StringConstraints(pattern=r"^[a-z_]{1,40}$")]
    question: Question
    expected_answer: Annotated[str, StringConstraints(min_length=1)]
    source_commit: SHA
    evidence: list[DatasetCitation] = Field(min_length=1)
    review_status: Literal["pending", "approved", "rejected", "changes_requested"]


def load_dataset(path: Path) -> tuple[list[EvaluationCase], str]:
    raw = path.read_bytes()
    cases = [EvaluationCase.model_validate_json(line) for line in raw.splitlines()]
    if not cases or len({case.id for case in cases}) != len(cases):
        raise ValueError("El dataset debe contener casos con identificadores únicos.")
    return cases, sha256(raw).hexdigest()


async def evaluate(path: Path, settings: Settings) -> dict:
    cases, digest = load_dataset(path)
    app = create_app(settings, dataset_sha256=digest)
    results = []
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://agent.test") as client:
        for case in cases:
            response = await client.post(
                "/analyze", json={
                    "question": case.question, "revision": case.source_commit, "category": case.category,
                },
            )
            row = {"id": case.id, "category": case.category, "http_status": response.status_code}
            if response.is_success:
                try:
                    report = AnalyzeResponse.model_validate_json(response.content)
                except ValueError:
                    row["response_structure"] = "invalid"
                else:
                    row.update(
                        response_structure="valid", sha=report.sha, analysis_id=report.analysis_id,
                        run_id=report.run_id, tracking_status=report.tracking_status,
                        validation_status=report.validation_status, termination=report.termination,
                        valid_citations=report.valid_citations, invalid_citations=report.invalid_citations,
                        latency_ms=report.latency_ms,
                    )
            else:
                row["response_structure"] = "not_available"
            results.append(row)

    latencies = [row["latency_ms"] for row in results if "latency_ms" in row]
    counts = Counter(row.get("validation_status", "no_response") for row in results)
    metrics = {
        "dataset_cases_valid": len(cases),
        "structured_responses": len(latencies),
        "cases_with_valid_citations": counts["valid"],
        "cases_with_invalid_citations": counts["invalid_citations"],
        "cases_with_insufficient_evidence": counts["insufficient_evidence"],
        "cases_incomplete": counts["incomplete"],
        "cases_without_structured_response": counts["no_response"],
        "valid_citations": sum(row.get("valid_citations", 0) for row in results),
        "invalid_citations": sum(row.get("invalid_citations", 0) for row in results),
        "analyses_recorded": sum(row.get("tracking_status") == "recorded" for row in results),
    }
    if latencies:
        metrics["latency_p50_ms"] = median(latencies)
    summary = {
        "dataset_sha256": digest,
        "provider": settings.provider,
        "semantic_quality": "pending_human_review",
        "metrics": metrics,
        "cases": results,
    }
    run_id = None
    if settings.mlflow_enabled:
        run_id = await asyncio.to_thread(
            Tracking(settings).record_evaluation, settings.provider, digest, metrics, summary,
        )
    return {
        **summary,
        "run_id": run_id,
        "tracking_status": ("recorded" if run_id else "failed") if settings.mlflow_enabled else "disabled",
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dataset", type=Path, default=Path(__file__).resolve().parents[1] / "datasets/evaluation.jsonl")
    parser.add_argument("--provider", choices=("mock", "openai"), default="mock")
    args = parser.parse_args()
    settings = Settings(provider=args.provider, mlflow_enabled=True)
    summary = asyncio.run(evaluate(args.dataset, settings))
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    count = len(summary["cases"])
    if not summary["run_id"] or summary["metrics"]["analyses_recorded"] != count:
        parser.exit(1, "La evaluación no produjo todos los registros MLflow.\n")


if __name__ == "__main__":
    main()
