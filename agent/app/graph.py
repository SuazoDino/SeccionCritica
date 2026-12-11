import asyncio
import json
from typing import Literal, TypedDict

from langgraph.graph import END, START, StateGraph

from .config import Settings
from .git_tools import Repository, Snippet
from .llm import Provider, ProviderDecision, ProviderError, ProviderTimeout
from .schemas import Action, Draft, Evidence, Finish
from .validation import CitationCounts, ValidationStatus, validate


class State(TypedDict, total=False):
    question: str
    sha: str
    observations: list[dict]
    observed: dict[int, Snippet]
    action: Action
    iterations: int
    provider_timed_out: bool
    provider_calls: int
    usage_reported_calls: int
    token_usage: dict[str, int]
    valid_citations: int
    invalid_citations: int
    draft: Draft
    evidence: list[Evidence]
    status: ValidationStatus
    termination: Literal["completed", "iteration_limit", "provider_error"]


def build_graph(repo: Repository, provider: Provider, settings: Settings):
    async def decide(state: State) -> State:
        def telemetry(usage: dict[str, int]) -> State:
            tokens = dict(state.get("token_usage", {}))
            for key, value in usage.items():
                tokens[key] = tokens.get(key, 0) + value
            return {
                "provider_calls": state.get("provider_calls", 0) + 1,
                "usage_reported_calls": state.get("usage_reported_calls", 0) + int(bool(usage)),
                "token_usage": tokens,
            }

        try:
            async with asyncio.timeout(settings.provider_timeout_seconds):
                decision = await provider.decide(state["question"], state["sha"], state["observations"])
        except (ProviderError, TimeoutError) as exc:
            warning = str(exc) if isinstance(exc, ProviderError) else "Tiempo del proveedor agotado."
            return {
                **telemetry(exc.usage if isinstance(exc, ProviderError) else {}),
                "draft": Draft(warnings=[warning]), "termination": "provider_error",
                "provider_timed_out": isinstance(exc, (TimeoutError, ProviderTimeout)),
            }
        action = decision.action if isinstance(decision, ProviderDecision) else decision
        stats = telemetry(decision.usage if isinstance(decision, ProviderDecision) else {})
        if isinstance(action, Finish):
            return {**stats, "draft": action.draft, "termination": "completed"}
        return {**stats, "action": action}

    async def observe(state: State) -> State:
        observation = await asyncio.to_thread(repo.execute, state["sha"], state["action"])
        entries = list(state["observations"])
        observed = dict(state["observed"])
        batch = {"message": observation.message, "evidence": []}
        # Las citas del modelo solo pueden apuntar a fragmentos enviados completos.
        limit = settings.max_context_chars
        if len(json.dumps([*entries, batch], ensure_ascii=False)) <= limit:
            for snippet in observation.snippets:
                number = len(observed) + 1
                item = {"id": number, **snippet.citation.model_dump(), "text": snippet.text}
                batch["evidence"].append(item)
                if len(json.dumps([*entries, batch], ensure_ascii=False)) > limit:
                    batch["evidence"].pop()
                    continue
                observed[number] = snippet
            entries.append(batch)

        iterations = state["iterations"] + 1
        update: State = {"iterations": iterations, "observations": entries, "observed": observed}
        if iterations >= settings.max_iterations:
            update["draft"] = Draft(warnings=["Se agotó el límite de iteraciones del agente."])
            update["termination"] = "iteration_limit"
        return update

    async def verify(state: State) -> State:
        if state["termination"] != "completed":
            return {"evidence": [], "status": "incomplete"}
        counts = CitationCounts()
        draft, evidence, status = await asyncio.to_thread(
            validate, repo, state["draft"], state["observed"], counts,
        )
        return {
            "draft": draft, "evidence": evidence, "status": status,
            "valid_citations": counts.valid, "invalid_citations": counts.invalid,
        }

    graph = StateGraph(State)
    graph.add_node("decide", decide)
    graph.add_node("observe", observe)
    graph.add_node("verify", verify)
    graph.add_edge(START, "decide")
    graph.add_conditional_edges("decide", lambda state: "termination" in state, {True: "verify", False: "observe"})
    graph.add_conditional_edges("observe", lambda state: "termination" in state, {True: "verify", False: "decide"})
    graph.add_edge("verify", END)
    return graph.compile()
