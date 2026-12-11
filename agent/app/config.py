from pathlib import Path
from typing import Literal

from pydantic import Field, HttpUrl, SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

STATE_DIR = Path(__file__).resolve().parents[1] / ".state"


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="ARCH_", extra="ignore", hide_input_in_errors=True)

    repo: Path = Path(__file__).resolve().parents[2]
    authorized_ref: str = Field(default="HEAD", pattern=r"^(HEAD|[a-fA-F0-9]{7,40})$")
    provider: Literal["mock", "openai"] = "mock"
    api_url: HttpUrl = "https://api.openai.com/v1/chat/completions"
    api_key: SecretStr | None = None
    model: str = ""
    allow_external_llm: bool = False
    provider_max_output_tokens: int = Field(default=1500, ge=1, le=8192)
    max_iterations: int = Field(default=5, ge=1, le=10)
    max_context_chars: int = Field(default=18000, ge=3000, le=60000)
    timeout_seconds: float = Field(default=30, gt=0, le=120)
    provider_timeout_seconds: float = Field(default=10, gt=0, le=60)
    mlflow_enabled: bool = False
    mlflow_tracking_uri: HttpUrl | None = None
    mlflow_dir: Path = STATE_DIR / "mlflow"
    mlflow_experiment: str = "seccioncritica-arqueologia"
    review_db: Path = STATE_DIR / "reviews.sqlite3"
    review_token: SecretStr | None = None
    drift_threshold: float = Field(default=0.30, gt=0, le=1)
    drift_min_samples: int = Field(default=5, ge=2)

    @model_validator(mode="after")
    def require_model(self):
        if self.provider == "openai" and not self.model.strip():
            raise ValueError("Define ARCH_MODEL para el proveedor openai.")
        return self
