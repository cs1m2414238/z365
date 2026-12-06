import worker
from fastapi.testclient import TestClient
from sandbox import Unavailable

def test_private_api_authentication_and_unqualified_execution(monkeypatch):
    monkeypatch.setattr(worker,"token","x"*40)
    class Closed:
        qualified=False
        qualification_id=""
        images={}
        def execute(self,*args,**kwargs): raise Unavailable()
    monkeypatch.setattr(worker,"sandbox",Closed())
    # No lifespan: this test deliberately supplies a closed admission gate.
    client=TestClient(worker.app)
    assert client.get("/internal/capabilities").status_code==401
    headers={"Authorization":"Bearer "+"x"*40}
    response=client.get("/internal/capabilities",headers=headers)
    assert response.json()["qualified"] is False
    assert response.json()["images"]=={}
    job={"language":"python3","image":"sha256:"+"a"*64,"source":"print(1)","input":"","timeLimitMs":1000,"memoryLimitMb":128}
    assert client.post("/internal/run",headers=headers,json=job).status_code==503
    assert client.post("/internal/run",headers=headers,json={**job,"runtime":"runc"}).status_code==422
