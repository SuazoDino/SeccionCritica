import asyncio
import sqlite3
import time
from secrets import compare_digest
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import Depends, FastAPI, Header, HTTPException, Query
from langsmith import tracing_context

from .config import Settings
from .git_tools import GitError, InvalidRevision, Repository
from .graph import build_graph
from .llm import Provider, make_provider
from .observability import MetricsFilters, analysis_features, load_samples, summarize
from .reviews import ReviewStore
from .schemas import AnalyzeRequest, AnalyzeResponse, Draft, ReviewDecision, ReviewRecord
from .tracking import Tracking


def create_app(
    settings: Settings | None = None, provider: Provider | None = None, *, dataset_sha256: str | None = None,
) -> FastAPI:
    settings = settings or Settings()
    provider = provider or make_provider(settings)
    tracker = Tracking(settings)
    reviews = ReviewStore(settings.review_db)
    api = FastAPI(title="Agente de arqueología de SeccionCritica")

    def require_reviewer(authorization: Annotated[str | None, Header()] = None):
        if not settings.review_token or not settings.review_token.get_secret_value():
            raise HTTPException(503, "Configura ARCH_REVIEW_TOKEN para habilitar la revisión.")
        expected = f"Bearer {settings.review_token.get_secret_value()}".encode()
        if not authorization or not compare_digest(authorization.encode(), expected):
            raise HTTPException(401, "Autorización de revisión inválida.")

    @api.get("/analyses/{analysis_id}", response_model=AnalyzeResponse, dependencies=[Depends(require_reviewer)])
    def get_report(analysis_id: UUID):
        try:
            result = reviews.get_report(str(analysis_id))
        except (OSError, sqlite3.Error):
            raise HTTPException(503, "Almacenamiento de revisión no disponible.") from None
        if result is None:
            raise HTTPException(404, "Informe no encontrado.")
        return result

    @api.get("/analyses/{analysis_id}/review", response_model=ReviewRecord, dependencies=[Depends(require_reviewer)])
    def get_review(analysis_id: UUID):
        try:
            result = reviews.get(str(analysis_id))
        except (OSError, sqlite3.Error):
            raise HTTPException(503, "Almacenamiento de revisión no disponible.") from None
        if result is None:
            raise HTTPException(404, "Análisis no encontrado.")
        return result

    @api.put("/analyses/{analysis_id}/review", response_model=ReviewRecord, dependencies=[Depends(require_reviewer)])
    def record_review(analysis_id: UUID, decision: ReviewDecision):
        try:
            result = reviews.decide(str(analysis_id), decision, tracker.sync_review)
        except (OSError, sqlite3.Error):
            raise HTTPException(503, "Almacenamiento de revisión no disponible.") from None
        if result is None:
            raise HTTPException(404, "Análisis no encontrado.")
        return result

    @api.get("/health")
    async def health():
        return {"status": "ok", "provider": provider.name}

    @api.get("/metrics/summary")
    def metrics_summary(filters: Annotated[MetricsFilters, Query()]):
        try:
            samples = load_samples(tracker, reviews, filters)
        except Exception:
            raise HTTPException(503, "La fuente de métricas no está disponible.") from None
        return summarize(samples, filters, settings.drift_min_samples)

    @api.post("/analyze", response_model=AnalyzeResponse)
    async def analyze(request: AnalyzeRequest):
        started = time.monotonic()
        deadline = started + settings.timeout_seconds
        analysis_id = str(uuid4())
        sha = None
        evidence = []
        result = {"iterations": 0}
        try:
            async with asyncio.timeout_at(asyncio.get_running_loop().time() + settings.timeout_seconds):
                repo = await asyncio.to_thread(Repository, settings.repo, settings.authorized_ref, deadline)
                sha = await asyncio.to_thread(repo.resolve, request.revision)
                with tracing_context(enabled=False):
                    async for result in build_graph(repo, provider, settings).astream(
                        {"question": request.question, "sha": sha, "observations": [],
                         "observed": {}, "iterations": 0},
                        config={"recursion_limit": 2 * settings.max_iterations + 4},
                        stream_mode="values",
                    ):
                        pass
                draft, evidence = result["draft"], result["evidence"]
                status, termination = result["status"], result["termination"]
        except TimeoutError:
            if sha is None:
                raise HTTPException(504, "Tiempo agotado al resolver la revisión.") from None
            draft = Draft(warnings=["Tiempo total de análisis agotado."])
            status, termination = "incomplete", "timeout"
        except InvalidRevision as exc:
            raise HTTPException(422, str(exc)) from exc
        except GitError:
            raise HTTPException(503, "Repositorio Git no disponible.") from None

        warnings = list(draft.warnings)
        if provider.name == "mock":
            warnings.append("Proveedor simulado. Su salida comprueba el flujo y no interpreta el diseño.")
        answer = "\n".join(item.text for item in draft.facts)
        if not answer:
            answer = "Evidencia insuficiente para afirmar una respuesta factual."
        report = AnalyzeResponse(
            analysis_id=analysis_id, sha=sha, provider=provider.name, answer=answer,
            facts=draft.facts, evidence=evidence, inferences=draft.inferences,
            warnings=warnings, recommendations=draft.recommendations,
            latency_ms=round((time.monotonic() - started) * 1000, 2),
            iterations=result["iterations"],
            provider_calls=result.get("provider_calls", 0),
            usage_reported_calls=result.get("usage_reported_calls", 0),
            token_usage=result.get("token_usage", {}),
            valid_citations=result.get("valid_citations", 0),
            invalid_citations=result.get("invalid_citations", 0),
            validation_status=status, termination=termination,
        )
        if settings.mlflow_enabled:
            report.run_id = await asyncio.to_thread(
                tracker.record_analysis, report, dataset_sha256,
                features=analysis_features(request.category, len(request.question), result.get("observed", {})),
                timed_out=termination == "timeout" or result.get("provider_timed_out", False),
            )
            report.tracking_status = "recorded" if report.run_id else "failed"
            if not report.run_id:
                report.warnings.append("MLflow no pudo registrar el análisis.")
        try:
            await asyncio.to_thread(reviews.register, report)
        except (OSError, sqlite3.Error):
            report.warnings.append("No se pudo abrir la revisión persistente de este informe.")
        return report

    return api


app = create_app()
