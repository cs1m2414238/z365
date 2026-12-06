# Isolated question execution service

The private FastAPI control plane accepts bounded Python jobs only after a real gVisor qualification suite passes. There is no host-process or runc fallback. Do not deploy the Docker control plane on the API/database host or expose it publicly.

## Dedicated Linux setup

Install Docker with the gVisor runsc runtime using the [official instructions](https://gvisor.dev/docs/user_guide/quick_start/docker/). On the execution host, build the trusted language image from this directory:

    docker build -f images/Dockerfile.python -t z365-python-sandbox:v1 images
    docker image inspect z365-python-sandbox:v1 --format '{{.Id}}'

Set RUNNER_PYTHON_IMAGE to the returned immutable sha256 image ID. The service refuses mutable tags and images with the wrong non-root user or protocol labels. Retain old image IDs for submission replay.

Set a private RUNNER_SERVICE_TOKEN of at least 32 characters and configure the same value on the Spring Boot API. Install requirements and run the control plane on the dedicated host's private interface or trusted tunnel:

    python -m pip install -r requirements.txt
    uvicorn worker:app --host 127.0.0.1 --port 8081 --workers 1 --limit-concurrency 8

The control-plane process needs access to its dedicated Docker daemon. Submitted-code containers never receive that socket, host mounts, backend credentials or expected outputs. If the control plane is containerized, its daemon connection is a privileged operator resource; keep it separate from the application host.

## Qualification and admission

Call POST /internal/qualify with Authorization: Bearer plus the configured token. Qualification executes accepted stdin/stdout, syntax/runtime error, wall-time, output, memory, PID, read-only-root, daemon-socket and network fixtures inside gVisor. GET /internal/capabilities reports qualified=false until all checks pass. Only then may an operator explicitly set RUNNER_ENABLED=true on the core API to validate and publish CODING or DEBUGGING questions. It remains false by default.

POST /internal/run accepts only language, pinned image, source, input, timeLimitMs and memoryLimitMb. Clients cannot select commands, mounts, runtime, network, privileges or arbitrary images. Requests and outputs are bounded. Two jobs at most are admitted by one control-plane process.

Each job uses UID/GID 10001, runtime runsc, no network, read-only root, dropped capabilities, no-new-privileges, bounded temporary filesystems, 0.5 CPU, memory/swap limits, 32 PIDs and bounded file descriptors/files. Docker output is attached before start and parsed outside the candidate container, with a combined 16 KiB stdout/stderr cap and external wall deadline. No candidate output is logged to Docker's disk logger. Failed cleanup closes admission and returns no grade. The API compares stdout with expected outputs outside the sandbox; the runner never receives answer keys.

The trusted launcher currently supports Python 3.13 only. JavaScript/Java qualification and TESTING/ENGINEERING contracts are follow-up milestones. Selecting them in a draft does not enable execution.

## Tests

    python -m pytest tests

Policy, framing, API-authentication and fail-closed tests do not execute submitted programs on the host. To run the real adversarial qualification on the dedicated gVisor host, set RUN_SANDBOX_TESTS=1 and RUNNER_PYTHON_IMAGE before running pytest. The real sandbox test is explicitly skipped elsewhere. The current Windows Docker environment lacks runsc, so live qualification has not been certified here.

Reference: [Docker security](https://docs.docker.com/engine/security/) and [Question Studio](../../docs/question-studio.md).
