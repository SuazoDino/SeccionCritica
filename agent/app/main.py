import asyncio
import time
from uuid import uuid4

from fastapi import FastAPI, HTTPException
from langsmith import tracing_context

from .config import Settings
from .git_tools import GitError, InvalidRevision, Repository
from .graph import build_graph
from .llm import Provider, make_provider
from .schemas import AnalyzeRequest, AnalyzeResponse, Draft


def create_app(settings: Settings | None = None, provider: Provider | None = None) -> FastAPI:
    settings = settings or Settings()
    provider = provider or make_provider(settings)
    api = FastAPI(title="Agente de arqueología de SeccionCritica")

    @api.get("/health")
    async def health():
        return {"status": "ok", "provider": provider.name}

    @api.post("/analyze", response_model=AnalyzeResponse)
    async def analyze(request: AnalyzeRequest):
        started = time.monotonic()
        deadline = started + settings.timeout_seconds
        analysis_id = str(uuid4())
        sha = None
        evidence = []
        try:
            async with asyncio.timeout_at(asyncio.get_running_loop().time() + settings.timeout_seconds):
                repo = await asyncio.to_thread(Repository, settings.repo, settings.authorized_ref, deadline)
                sha = await asyncio.to_thread(repo.resolve, request.revision)
                with tracing_context(enabled=False):
                    result = await build_graph(repo, provider, settings).ainvoke(
                        {"question": request.question, "sha": sha, "observations": [],
                         "observed": {}, "iterations": 0},
                        config={"recursion_limit": 2 * settings.max_iterations + 4},
                    )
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
        return AnalyzeResponse(
            analysis_id=analysis_id, sha=sha, provider=provider.name, answer=answer,
            facts=draft.facts, evidence=evidence, inferences=draft.inferences,
            warnings=warnings, recommendations=draft.recommendations,
            latency_ms=round((time.monotonic() - started) * 1000, 2),
            validation_status=status, termination=termination,
        )

    return api


app = create_app()
