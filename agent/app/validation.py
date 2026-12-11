from dataclasses import dataclass
from typing import Literal

from .git_tools import GitError, Repository, Snippet
from .schemas import Draft, Evidence, Statement

ValidationStatus = Literal["valid", "insufficient_evidence", "invalid_citations", "incomplete"]


@dataclass
class CitationCounts:
    valid: int = 0
    invalid: int = 0


def validate(
    repo: Repository, draft: Draft, observed: dict[int, Snippet], counts: CitationCounts | None = None,
) -> tuple[Draft, list[Evidence], ValidationStatus]:
    checked: dict[int, Evidence | None] = {}

    def filter_statements(statements: list[Statement]) -> list[Statement]:
        valid = []
        for item in statements:
            for evidence_id in item.evidence_ids:
                if evidence_id in checked:
                    continue
                snippet = observed.get(evidence_id)
                checked[evidence_id] = None
                if snippet is None:
                    continue
                cite = snippet.citation
                try:
                    actual = repo.read(cite.sha, cite.path, cite.start_line, cite.end_line)
                except GitError:
                    continue
                if actual == snippet:
                    checked[evidence_id] = Evidence(id=evidence_id, **cite.model_dump())
            if all(checked[number] is not None for number in item.evidence_ids):
                valid.append(item)
        return valid

    facts = filter_statements(draft.facts)
    inferences = filter_statements(draft.inferences)
    used = {number for item in facts + inferences for number in item.evidence_ids}
    evidence = [cite for number, cite in sorted(checked.items()) if number in used and cite is not None]
    invalid = sum(cite is None for cite in checked.values())
    if counts is not None:
        counts.valid = len(checked) - invalid
        counts.invalid = invalid
    warnings = list(draft.warnings)
    if invalid:
        status = "invalid_citations"
        warnings.append("Se omitieron afirmaciones con citas sin respaldo verificable.")
    elif evidence:
        status = "valid"
    else:
        status = "insufficient_evidence"

    # Los avisos del sistema se agregan aparte del límite impuesto al modelo.
    result = draft.model_copy(update={"facts": facts, "inferences": inferences, "warnings": warnings})
    return result, evidence, status
