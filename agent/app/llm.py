import json
import re
from dataclasses import dataclass
from typing import Literal, Protocol

import httpx
from pydantic import TypeAdapter, ValidationError

from .config import Settings
from .prompts import SYSTEM_PROMPT
from .schemas import Action, Draft, Finish, Search, Statement

ACTION_SCHEMA = TypeAdapter(Action)
MAX_RESPONSE_BYTES = 32000


class ProviderError(Exception):
    def __init__(self, message: str, usage: dict[str, int] | None = None):
        super().__init__(message)
        self.usage = usage or {}


class ProviderTimeout(ProviderError):
    pass


@dataclass(frozen=True)
class ProviderDecision:
    action: Action
    usage: dict[str, int]


def token_usage(payload: dict) -> dict[str, int]:
    usage = payload.get("usage")
    if not isinstance(usage, dict):
        return {}
    return {
        key: usage[key] for key in ("prompt_tokens", "completion_tokens", "total_tokens")
        if type(usage.get(key)) is int and usage[key] >= 0
    }


class Provider(Protocol):
    name: Literal["mock", "openai"]

    async def decide(self, question: str, sha: str, observations: list[dict]) -> Action | ProviderDecision:
        ...


class MockProvider:
    """Simula selección y salida; cita fragmentos reales sin consultar el dataset."""

    name: Literal["mock"] = "mock"

    async def decide(self, question: str, sha: str, observations: list[dict]) -> Action:
        if not observations:
            # Cada tramo empieza con una mayúscula seguida solo de minúsculas o dígitos: sin ambigüedad, no hay
            # retroceso exponencial (ReDoS) aunque la pregunta sea larga o maliciosa.
            symbol = re.search(r"\b[A-Z][a-z]+(?:[A-Z][a-z0-9]*)+\b", question[:2000])
            if symbol:
                return Search(tool="search", symbol=symbol.group()[:80])
        for observation in observations:
            for snippet in observation["evidence"]:
                if snippet["sha"] == sha and snippet["text"].strip():
                    return Finish(tool="finish", draft=Draft(
                        facts=[Statement(
                            text="El símbolo aparece en el fragmento recuperado: " + snippet["text"].strip()[:1200],
                            evidence_ids=[snippet["id"]],
                        )],
                    ))
        return Finish(tool="finish", draft=Draft(
            warnings=["El proveedor simulado no encontró un símbolo Java con evidencia."]
        ))


class OpenAICompatibleProvider:
    name: Literal["openai"] = "openai"

    def __init__(self, settings: Settings):
        self.settings = settings

    async def decide(self, question: str, sha: str, observations: list[dict]) -> ProviderDecision:
        settings = self.settings
        if not settings.allow_external_llm:
            raise ProviderError("Envío al proveedor deshabilitado. Se requiere autorización explícita.")
        headers = {}
        if settings.api_key:
            headers["Authorization"] = "Bearer " + settings.api_key.get_secret_value()
        request = {
            "model": settings.model,
            "max_tokens": settings.provider_max_output_tokens,
            "messages": [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": json.dumps({
                    "question": question, "sha": sha, "observations": observations,
                }, ensure_ascii=False)},
            ],
        }
        usage = {}
        try:
            async with httpx.AsyncClient(timeout=settings.provider_timeout_seconds) as client:
                async with client.stream(
                    "POST", str(settings.api_url), json=request, headers=headers,
                ) as response:
                    response.raise_for_status()
                    body = bytearray()
                    async for chunk in response.aiter_bytes():
                        if len(body) + len(chunk) > MAX_RESPONSE_BYTES:
                            raise ProviderError("La respuesta del proveedor excedió el límite.")
                        body.extend(chunk)
            payload = json.loads(body)
            if not isinstance(payload, dict):
                raise ValueError("Formato de respuesta inesperado.")
            usage = token_usage(payload)
            content = payload["choices"][0]["message"]["content"]
            return ProviderDecision(ACTION_SCHEMA.validate_json(content), usage)
        except httpx.TimeoutException as exc:
            raise ProviderTimeout("El proveedor excedió su tiempo de respuesta.") from exc
        except httpx.HTTPStatusError as exc:
            raise ProviderError(f"El proveedor devolvió HTTP {exc.response.status_code}.") from exc
        except httpx.HTTPError as exc:
            raise ProviderError("No se pudo comunicar con el proveedor.") from exc
        except (ValidationError, ValueError, TypeError, KeyError, IndexError) as exc:
            raise ProviderError("El proveedor devolvió una acción inválida.", usage) from exc


def make_provider(settings: Settings) -> Provider:
    if settings.provider == "mock":
        return MockProvider()
    return OpenAICompatibleProvider(settings)
