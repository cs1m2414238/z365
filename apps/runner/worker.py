"""Authenticated private runner API. Never expose this service to the public Internet."""
import hmac
import os
from contextlib import asynccontextmanager
from dataclasses import asdict
from threading import BoundedSemaphore
import docker
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, ConfigDict, Field
from sandbox import Sandbox, Unavailable

token = os.environ.get("RUNNER_SERVICE_TOKEN", "")
admission = BoundedSemaphore(2)
sandbox = None

@asynccontextmanager
async def lifespan(app):
    global sandbox
    if len(token) < 32:
        raise RuntimeError("Set a private RUNNER_SERVICE_TOKEN of at least 32 characters.")
    images = {lang:os.environ[key] for lang,key in (
        ("python3","RUNNER_PYTHON_IMAGE"),) if os.environ.get(key)}
    sandbox = Sandbox(docker.from_env(timeout=5),images)
    yield
    sandbox.client.close()

app = FastAPI(lifespan=lifespan,docs_url=None,redoc_url=None,openapi_url=None)

def authenticate(authorization: str = Header(default="")):
    if len(token) < 32 or not hmac.compare_digest(authorization, "Bearer " + token):
        raise HTTPException(401,"Runner authentication required.")

class Job(BaseModel):
    model_config = ConfigDict(extra="forbid",strict=True)
    language: str = Field(pattern="^python3$")
    image: str = Field(pattern="^sha256:[a-f0-9]{64}$")
    source: str = Field(min_length=1,max_length=24000)
    input: str = Field(max_length=8000)
    timeLimitMs: int = Field(ge=250,le=5000)
    memoryLimitMb: int = Field(ge=64,le=256)

@app.get("/internal/capabilities",dependencies=[Depends(authenticate)])
def capabilities():
    return {"protocol":"1","runtime":"runsc","qualified":sandbox.qualified,
            "qualificationId":sandbox.qualification_id,"images":sandbox.images if sandbox.qualified else {}}

@app.post("/internal/qualify",dependencies=[Depends(authenticate)])
def qualify():
    if not admission.acquire(blocking=False):
        raise HTTPException(429,"Runner busy.")
    try:
        return {"passed":True,"checks":sandbox.qualify()}
    except Exception:
        raise HTTPException(503,"Sandbox qualification failed. Code admission remains disabled.") from None
    finally:
        admission.release()

@app.post("/internal/run",dependencies=[Depends(authenticate)])
def run(job: Job):
    if not admission.acquire(blocking=False):
        raise HTTPException(429,"Runner busy.")
    try:
        return asdict(sandbox.execute(job.language,job.image,job.source,job.input,job.timeLimitMs,job.memoryLimitMb))
    except Exception:
        raise HTTPException(503,"Qualified sandbox unavailable. No grade assigned.") from None
    finally:
        admission.release()
