FROM python:3.15-slim-bookworm@sha256:703fe652e2a2e47adbeaad9e7513221004a80f013c7c2e01a5ddccf2854c43cc

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    MPLCONFIGDIR=/tmp/matplotlib \
    ARCH_PROVIDER=mock \
    ARCH_REPO=/repo

RUN apt-get update \
    && apt-get install -y --no-install-recommends git \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 agent \
    && useradd --uid 10001 --gid 10001 --create-home --no-log-init agent \
    && install -d -o agent -g agent /repo /var/lib/agent /var/lib/mlflow /var/lib/mlflow/artifacts

WORKDIR /srv/agent
COPY requirements-linux-py312.lock.txt ./
RUN python -m pip install --no-cache-dir -r requirements-linux-py312.lock.txt && python -m pip check
COPY app/ app/

USER 10001:10001
EXPOSE 8000 5000
CMD ["python", "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
