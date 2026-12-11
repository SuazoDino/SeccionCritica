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
from .tracking import MOCK_VERSION, Tracking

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


def select_cases(cases: list[EvaluationCase], ids: list[str] | None) -> list[EvaluationCase]:
    if ids is None:
        return cases
    by_id = {case.id: case for case in cases}
    if not ids or len(set(ids)) != len(ids) or any(case_id not in by_id for case_id in ids):
        raise ValueError("Indica IDs existentes y distintos en el dataset.")
    return [by_id[case_id] for case_id in ids]


async def evaluate(path: Path, settings: Settings, case_ids: list[str] | None = None) -> dict:
    if settings.provider == "openai":
        if not settings.allow_external_llm:
            raise ValueError("La evaluación real requiere autorización explícita de envío.")
        if not case_ids or len(case_ids) > 3:
            raise ValueError("Selecciona entre uno y tres casos para una evaluación real.")
    cases, digest = load_dataset(path)
    selected = select_cases(cases, case_ids)
    app = create_app(settings, dataset_sha256=digest)
    results = []
    async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://agent.test") as client:
        for case in selected:
            response = await client.post(
                "/analyze", json={
                    "question": case.question, "revision": case.source_commit, "category": case.category,
                },
            )
            row = {
                "id": case.id, "category": case.category, "reference_status": case.review_status,
                "source_commit": case.source_commit, "http_status": response.status_code,
            }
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
                        latency_ms=report.latency_ms, iterations=report.iterations,
                        review_status=report.review_status, provider_calls=report.provider_calls,
                        usage_reported_calls=report.usage_reported_calls, token_usage=report.token_usage,
                    )
            else:
                row["response_structure"] = "not_available"
            results.append(row)

    latencies = [row["latency_ms"] for row in results if "latency_ms" in row]
    counts = Counter(row.get("validation_status", "no_response") for row in results)
    metrics = {
        "dataset_cases_valid": len(cases),
        "selected_cases": len(selected),
        "structured_responses": len(latencies),
        "cases_with_valid_citations": counts["valid"],
        "cases_with_invalid_citations": counts["invalid_citations"],
        "cases_with_insufficient_evidence": counts["insufficient_evidence"],
        "cases_incomplete": counts["incomplete"],
        "cases_without_structured_response": counts["no_response"],
        "valid_citations": sum(row.get("valid_citations", 0) for row in results),
        "invalid_citations": sum(row.get("invalid_citations", 0) for row in results),
        "analyses_recorded": sum(row.get("tracking_status") == "recorded" for row in results),
        "iterations": sum(row.get("iterations", 0) for row in results),
        "provider_calls": sum(row.get("provider_calls", 0) for row in results),
        "usage_reported_calls": sum(row.get("usage_reported_calls", 0) for row in results),
    }
    for key in ("prompt_tokens", "completion_tokens", "total_tokens"):
        reported = [row["token_usage"][key] for row in results if key in row.get("token_usage", {})]
        if reported:
            metrics[key] = sum(reported)
    if latencies:
        metrics["latency_p50_ms"] = median(latencies)
    summary = {
        "dataset_sha256": digest,
        "provider": settings.provider,
        "model": MOCK_VERSION if settings.provider == "mock" else settings.model,
        "selected_case_ids": [case.id for case in selected],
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
    parser.add_argument("--case", action="append", metavar="ID", help="ID del caso. Se puede repetir.")
    parser.add_argument(
        "--allow-code-egress", action="store_true",
        help="Autoriza el envío de la pregunta y de fragmentos Git al endpoint configurado.",
    )
    args = parser.parse_args()
    if args.provider == "openai" and not args.allow_code_egress:
        parser.error("La evaluación real requiere --allow-code-egress.")
    settings = Settings(
        provider=args.provider, mlflow_enabled=True, allow_external_llm=args.allow_code_egress,
    )
    try:
        summary = asyncio.run(evaluate(args.dataset, settings, args.case))
    except ValueError as exc:
        parser.error(str(exc))
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    count = len(summary["cases"])
    if not summary["run_id"] or summary["metrics"]["analyses_recorded"] != count:
        parser.exit(1, "La evaluación no produjo todos los registros MLflow.\n")
    if any(case.get("termination") != "completed" for case in summary["cases"]):
        parser.exit(1, "Uno o más análisis terminaron de forma incompleta.\n")


if __name__ == "__main__":
    main()
