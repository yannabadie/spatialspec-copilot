# syntax=docker/dockerfile:1
# SpatialSpec relay image. Build context is the repository root:
#   docker build --file relay/Dockerfile --tag spatialspec-relay .
# The base image is pinned by digest.
FROM python:3.13-slim@sha256:608ead88b4be5e5f73e861b3fc7cc07076c9565a907051140a252e4d7be36534

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

# Non-root runtime user.
RUN groupadd --system --gid 10001 relay \
 && useradd --system --uid 10001 --gid relay --no-create-home --shell /usr/sbin/nologin relay

WORKDIR /srv

# Hashed, fully pinned dependencies (--require-hashes).
COPY relay/requirements.txt /srv/requirements.txt
RUN pip install --no-cache-dir --only-binary=:all: --require-hashes -r /srv/requirements.txt

# Frozen prompt contracts and relay Python package.
# prompt.py resolves contracts from /srv/relay/app/../../contracts/change-request-v1.
COPY contracts/change-request-v1/ /srv/contracts/change-request-v1/
COPY relay/app/ /srv/relay/app/

# COPY keeps the source modes; the runtime user must be able to read them.
RUN chmod -R a+rX /srv

ENV PYTHONPATH=/srv/relay

USER 10001:10001
EXPOSE 8080

# One process, eight threads; access log disabled (Cloud Run request logs are
# excluded in the project logging sink; our own logs are one JSON line each).
CMD ["gunicorn", "--chdir", "/srv/relay", "--bind", "0.0.0.0:8080", "--workers", "1", "--threads", "8", "--timeout", "45", "--graceful-timeout", "45", "--access-logfile", "/dev/null", "--error-logfile", "-", "--log-level", "error", "app.main:create_app()"]
