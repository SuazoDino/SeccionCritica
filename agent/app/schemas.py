from datetime import datetime
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, StringConstraints

Revision = Annotated[str, StringConstraints(pattern=r"^(HEAD|[a-fA-F0-9]{7,40})$")]
Question = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=2000)]
Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1600)]
PathArg = Annotated[str, StringConstraints(min_length=1, max_length=240)]
Line = Annotated[int, Field(strict=True, ge=1, le=100000)]
EvidenceID = Annotated[int, Field(strict=True, ge=1)]


class InputModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class AnalyzeRequest(InputModel):
    question: Question
    revision: Revision
    category: Annotated[str, StringConstraints(pattern=r"^[a-z_]{1,40}$")] | None = None


class Search(InputModel):
    tool: Literal["search"]
    symbol: Annotated[str, StringConstraints(pattern=r"^[A-Za-z_$][A-Za-z0-9_.$-]{1,79}$")]


class Read(InputModel):
    tool: Literal["read"]
    path: PathArg
    revision: Revision | None = None
    start_line: Line
    end_line: Line


class History(InputModel):
    tool: Literal["history"]
    path: PathArg


class Compare(InputModel):
    tool: Literal["compare"]
    path: PathArg
    other_revision: Revision


class Design(InputModel):
    tool: Literal["design"]
    topic: Literal["dependencies", "contracts"]


class Statement(InputModel):
    text: Text
    evidence_ids: list[EvidenceID] = Field(min_length=1, max_length=8)


class Draft(InputModel):
    facts: list[Statement] = Field(default_factory=list, max_length=8)
    inferences: list[Statement] = Field(default_factory=list, max_length=4)
    warnings: list[Text] = Field(default_factory=list, max_length=4)
    recommendations: list[Text] = Field(default_factory=list, max_length=4)


class Finish(InputModel):
    tool: Literal["finish"]
    draft: Draft


Action = Annotated[Search | Read | History | Compare | Design | Finish, Field(discriminator="tool")]


class Citation(BaseModel):
    sha: str
    path: str
    start_line: Line
    end_line: Line


class Evidence(Citation):
    id: EvidenceID


ReviewStatus = Literal["pending", "approved", "rejected", "changes_requested"]
TrackingStatus = Literal["disabled", "recorded", "failed"]


class ReviewDecision(InputModel):
    status: ReviewStatus
    notes: Annotated[str, StringConstraints(strip_whitespace=True, max_length=2000)] = ""


class ReviewRecord(BaseModel):
    analysis_id: str
    run_id: str | None
    status: ReviewStatus
    notes: str
    reviewed_at: datetime | None
    mlflow_sync: Literal["synced", "failed", "not_linked"]


class AnalyzeResponse(BaseModel):
    analysis_id: str
    sha: str
    provider: Literal["mock", "openai"]
    answer: str
    facts: list[Statement]
    evidence: list[Evidence]
    inferences: list[Statement]
    warnings: list[str]
    recommendations: list[str]
    latency_ms: float
    iterations: int = 0
    provider_calls: int = 0
    usage_reported_calls: int = 0
    token_usage: dict[str, int] = Field(default_factory=dict)
    valid_citations: int = 0
    invalid_citations: int = 0
    run_id: str | None = None
    tracking_status: TrackingStatus = "disabled"
    validation_status: Literal["valid", "insufficient_evidence", "invalid_citations", "incomplete"]
    review_status: ReviewStatus = "pending"
    termination: Literal["completed", "iteration_limit", "timeout", "provider_error"]
