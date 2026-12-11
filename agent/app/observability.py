"""Métricas calculadas sobre runs de análisis registrados en MLflow."""

import json
from collections import Counter, defaultdict
from dataclasses import dataclass
from hashlib import sha256
from math import isfinite
from statistics import mean
from typing import TYPE_CHECKING, Literal

from pydantic import BaseModel, ConfigDict, Field

if TYPE_CHECKING:
    from .git_tools import Snippet
    from .reviews import ReviewStore
    from .tracking import Tracking

DIMENSIONS = ("provider", "model", "prompt_sha256", "sha")
REVIEW_STATES = ("pending", "approved", "rejected", "changes_requested")
TERMINATIONS = ("completed", "iteration_limit", "provider_error", "timeout")
ASSESSED = ("valid", "insufficient_evidence", "invalid_citations")


class MetricsFilters(BaseModel):
    model_config = ConfigDict(extra="forbid")
    provider: Literal["mock", "openai"] | None = None
    model: str | None = Field(default=None, max_length=200)
    prompt_sha256: str | None = Field(default=None, pattern=r"^[a-f0-9]{64}$")
    sha: str | None = Field(default=None, pattern=r"^[a-f0-9]{40}$")
    dataset_sha256: str | None = Field(default=None, pattern=r"^[a-f0-9]{64}$")


@dataclass(frozen=True)
class Features:
    category: str | None = None
    question_chars: int | None = None
    context_chars: int | None = None
    components: tuple[str, ...] | None = None


def analysis_features(category: str | None, question_chars: int, observed: dict[int, "Snippet"]) -> Features:
    def component(path: str) -> str:
        if "/seccioncritica/" in path:
            branch = "test" if "/src/test/" in path else "main"
            relative = path.split("/seccioncritica/", 1)[1]
            return f"{branch}/{relative.split('/', 1)[0]}" if "/" in relative else f"{branch}/root"
        if path.startswith("docs/"):
            return "docs"
        return "build" if path.endswith("/pom.xml") else "resources"

    return Features(
        category=category, question_chars=question_chars,
        context_chars=sum(len(item.text) for item in observed.values()),
        components=tuple(sorted({component(item.citation.path) for item in observed.values()})),
    )


@dataclass(frozen=True)
class AnalysisSample:
    provider: str | None = None
    model: str | None = None
    prompt_sha256: str | None = None
    sha: str | None = None
    latency_ms: float | None = None
    iterations: float | None = None
    valid_citations: int | None = None
    invalid_citations: int | None = None
    termination: str | None = None
    validation_status: str | None = None
    timeout: bool | None = None
    review_status: str | None = None
    features: Features = Features()
    run_id: str | None = None


def percentile(values: list[float], quantile: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    index = (len(ordered) - 1) * quantile
    left = int(index)
    return ordered[left] + (ordered[min(left + 1, len(ordered) - 1)] - ordered[left]) * (index - left)


def ratio(numerator: int, denominator: int) -> float | None:
    return numerator / denominator if denominator else None


def aggregate(samples: list[AnalysisSample]) -> dict:
    latencies = [sample.latency_ms for sample in samples if sample.latency_ms is not None]
    iterations = [sample.iterations for sample in samples if sample.iterations is not None]
    terminations = [sample.termination for sample in samples if sample.termination in TERMINATIONS]
    timeouts = [sample.timeout for sample in samples if sample.timeout is not None]
    assessed = [sample.validation_status for sample in samples if sample.validation_status in ASSESSED]
    citations = [
        (sample.valid_citations, sample.invalid_citations) for sample in samples
        if sample.valid_citations is not None and sample.invalid_citations is not None
    ]
    valid = sum(a for a, _ in citations)
    invalid = sum(b for _, b in citations)
    reviews = Counter(sample.review_status for sample in samples if sample.review_status in REVIEW_STATES)
    decided = sum(reviews[state] for state in REVIEW_STATES if state != "pending")

    return {
        "analysis_count": len(samples),
        "latency_p50_ms": percentile(latencies, 0.50),
        "latency_p95_ms": percentile(latencies, 0.95),
        "error_rate": ratio(sum(status != "completed" for status in terminations), len(terminations)),
        "timeouts": sum(timeouts) if timeouts else None,
        "mean_react_iterations": mean(iterations) if iterations else None,
        "insufficient_evidence_rate": ratio(assessed.count("insufficient_evidence"), len(assessed)),
        "valid_citation_ratio": ratio(valid, valid + invalid),
        "citation_counts": {"valid": valid if citations else None, "invalid": invalid if citations else None},
        "reviews": {state: reviews[state] if reviews else None for state in REVIEW_STATES},
        "approval_rate": ratio(reviews["approved"], decided),
        "coverage": {
            "latency": len(latencies), "termination": len(terminations), "timeouts": len(timeouts),
            "iterations": len(iterations), "assessed_for_evidence": len(assessed),
            "citation_counts": len(citations), "review_status": sum(reviews.values()), "human_decisions": decided,
        },
    }


def _number(metrics: dict, key: str) -> float | None:
    value = metrics.get(key)
    return value if value is not None and isfinite(value) and value >= 0 else None


def _count(metrics: dict, key: str) -> int | None:
    value = _number(metrics, key)
    return int(value) if value is not None and value == int(value) else None


def _components(raw: str | None) -> tuple[str, ...] | None:
    if raw is None:
        return None
    try:
        value = json.loads(raw)
    except ValueError:
        return None
    return tuple(value) if isinstance(value, list) and all(isinstance(item, str) for item in value) else None


def load_samples(tracker: "Tracking", reviews: "ReviewStore", filters: MetricsFilters) -> list[AnalysisSample]:
    filters_used = filters.model_dump(exclude_none=True)
    runs = [
        run for run in tracker.analysis_runs()
        if all(run.data.params.get(key) == value for key, value in filters_used.items())
    ]
    statuses = reviews.statuses()
    samples = []
    for run in runs:
        params, tags, metrics = run.data.params, run.data.tags, run.data.metrics
        termination = tags.get("termination")
        timeout = tags.get("timed_out")
        if timeout in {"true", "false"}:
            has_timeout = timeout == "true"
        else:
            # Los runs anteriores no distinguen timeout del proveedor de otros errores del proveedor.
            has_timeout = {"timeout": True, "completed": False, "iteration_limit": False}.get(termination)
        samples.append(AnalysisSample(
            **{dimension: params.get(dimension) for dimension in DIMENSIONS},
            latency_ms=_number(metrics, "latency_ms"), iterations=_number(metrics, "iterations"),
            valid_citations=_count(metrics, "valid_citations"), invalid_citations=_count(metrics, "invalid_citations"),
            termination=termination, validation_status=tags.get("validation_status"), timeout=has_timeout,
            review_status=statuses.get(tags.get("analysis_id"), tags.get("review_status")),
            run_id=run.info.run_id,
            features=Features(
                category=tags.get("question_category"), question_chars=_count(metrics, "question_chars"),
                context_chars=_count(metrics, "context_chars"), components=_components(tags.get("components")),
            ),
        ))
    return samples


def cohort_id(label: str, run_ids: list[str]) -> str:
    fingerprint = sha256("\n".join(run_ids).encode("utf-8")).hexdigest()[:12]
    return f"{label}-{fingerprint}"


def summarize(samples: list[AnalysisSample], filters: MetricsFilters, min_samples: int) -> dict:
    grouped = defaultdict(list)
    for sample in samples:
        grouped[tuple(getattr(sample, dimension) for dimension in DIMENSIONS)].append(sample)
    groups = []
    for key, cohort in sorted(grouped.items(), key=lambda item: tuple(value or "" for value in item[0])):
        metrics = aggregate(cohort)
        warnings = []
        if len(cohort) < min_samples:
            warnings.append("Muestra pequeña para interpretar percentiles y tasas.")
        if metrics["approval_rate"] is None:
            warnings.append("Sin decisiones humanas para estimar una tasa de aprobación.")
        if metrics["valid_citation_ratio"] is None:
            warnings.append("Sin citas evaluadas para estimar una proporción válida.")
        if metrics["coverage"]["timeouts"] < len(cohort):
            warnings.append("Cobertura parcial de timeouts. El conteo usa solo resultados conocidos.")
        if any(value is None for value in key):
            warnings.append("Cohorte con metadatos de ejecución incompletos.")
        if len(cohort) > metrics["coverage"]["assessed_for_evidence"]:
            warnings.append("La tasa de evidencia utiliza solo análisis con validación de salida.")
        run_ids = [sample.run_id for sample in cohort if sample.run_id]
        groups.append({
            "cohort_id": cohort_id("recorded", run_ids) if run_ids else None,
            "cohort": dict(zip(DIMENSIONS, key)), "metrics": metrics, "warnings": warnings,
        })
    return {
        "source": "mlflow_analysis_runs",
        "sample_size": len(samples),
        "min_samples": min_samples,
        "filters": filters.model_dump(),
        "groups": groups,
        "warnings": [] if samples else ["Sin análisis registrados para los filtros seleccionados."],
    }
