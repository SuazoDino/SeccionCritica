import json
import re
from typing import Literal, Protocol

import httpx
from pydantic import TypeAdapter, ValidationError

from .config import Settings
from .prompts import SYSTEM_PROMPT
from .schemas import Action, Draft, Finish, Search, Statement

ACTION_SCHEMA = TypeAdapter(Action)
MAX_RESPONSE_BYTES = 32000


class ProviderError(Exception):
    pass


class ProviderTimeout(ProviderError):
    pass


class Provider(Protocol):
    name: Literal["mock", "openai"]

    async def decide(self, question: str, sha: str, observations: list[dict]) -> Action:
        ...


class MockProvider:
    """Simula selección y salida; cita fragmentos reales sin consultar el dataset."""

    name: Literal["mock"] = "mock"

    async def decide(self, question: str, sha: str, observations: list[dict]) -> Action:
        if not observations:
            symbol = re.search(r"\b[A-Z][a-z]+(?:[A-Z][A-Za-z]+)+\b", question)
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

    async def decide(self, question: str, sha: str, observations: list[dict]) -> Action:
        settings = self.settings
        headers = {}
        if settings.api_key:
            headers["Authorization"] = "Bearer " + settings.api_key.get_secret_value()
        request = {
            "model": settings.model,
            "max_tokens": 1500,
            "messages": [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": json.dumps({
                    "question": question, "sha": sha, "observations": observations,
                }, ensure_ascii=False)},
            ],
        }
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
            content = json.loads(body)["choices"][0]["message"]["content"]
            return ACTION_SCHEMA.validate_json(content)
        except httpx.TimeoutException as exc:
            raise ProviderTimeout("El proveedor excedió su tiempo de respuesta.") from exc
        except httpx.HTTPStatusError as exc:
            raise ProviderError(f"El proveedor devolvió HTTP {exc.response.status_code}.") from exc
        except httpx.HTTPError as exc:
            raise ProviderError("No se pudo comunicar con el proveedor.") from exc
        except (ValidationError, ValueError, TypeError, KeyError, IndexError) as exc:
            raise ProviderError("El proveedor devolvió una acción inválida.") from exc


def make_provider(settings: Settings) -> Provider:
    if settings.provider == "mock":
        return MockProvider()
    return OpenAICompatibleProvider(settings)
