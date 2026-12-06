"""Opt-in tests must run against the dedicated gVisor execution host, never runc."""
import os
import docker
import pytest
from sandbox import Sandbox

@pytest.mark.skipif(os.environ.get("RUN_SANDBOX_TESTS")!="1",reason="Requires a dedicated gVisor host and pinned image")
def test_real_adversarial_qualification():
    image=os.environ["RUNNER_PYTHON_IMAGE"]
    client=docker.from_env(timeout=5)
    try:
        sandbox=Sandbox(client,{"python3":image})
        checks=sandbox.qualify()
        assert sandbox.qualified
        assert all(item["passed"] for item in checks["python3"])
        result=sandbox.execute("python3",image,"print(int(input())*2)","21",1000,128)
        assert result.verdict=="OK" and result.stdout.strip()=="42"
    finally: client.close()
