import io
import socket
import struct
import threading
import time
import pytest
from sandbox import Sandbox, Unavailable, capture

def stream_frame(body,channel=1):
    return bytes([channel,0,0,0])+struct.pack(">I",len(body))+body

def read_frames(data):
    left,right=socket.socketpair()
    def send():
        try: left.sendall(data)
        finally: left.close()
    threading.Thread(target=send,daemon=True).start()
    try:
        with right.makefile("rb",buffering=0) as stream:
            return capture(stream,time.monotonic()+1)
    finally: right.close()

def test_capture_preserves_stdout_without_leaking_stderr():
    assert read_frames(stream_frame(b"hello")+stream_frame(b"private stderr",2))=="hello"

def test_output_limit_is_enforced_before_allocating_frame():
    with pytest.raises(OverflowError):
        read_frames(stream_frame(b"x"*17000))

def test_runc_is_never_an_execution_fallback():
    class Client:
        def info(self): return {"OSType":"linux","Runtimes":{"runc":{}}}
    with pytest.raises(Unavailable,match="gVisor"):
        Sandbox(Client(),{"python3":"sha256:"+"a"*64}).inspect()

def test_container_policy_has_no_mounts_network_privileges_or_credentials():
    options=Sandbox(None,{}).options("sha256:"+"a"*64,"python3","print(1)","",128)
    assert options["runtime"]=="runsc"
    assert options["network_mode"]=="none"
    assert options["read_only"] is True
    assert options["user"]=="10001:10001"
    assert options["cap_drop"]==["ALL"]
    assert options["security_opt"]==["no-new-privileges:true"]
    assert options["pids_limit"]==32
    assert options["mem_limit"]==options["memswap_limit"]=="128m"
    assert "volumes" not in options and "mounts" not in options
    assert set(options["environment"])=={"Z365_SOURCE","Z365_INPUT"}

def test_unqualified_images_never_start_containers():
    with pytest.raises(Unavailable):
        Sandbox(None,{"python3":"sha256:"+"a"*64}).execute("python3","sha256:"+"a"*64,"print(1)","",1000,128)

@pytest.mark.parametrize("failure",["remove","stream"])
def test_cleanup_failure_discards_outcome_and_closes_admission(monkeypatch,failure):
    import sandbox
    monkeypatch.setattr(sandbox,"capture",lambda stream,deadline: "ok")
    class Stream:
        def close(self):
            if failure=="stream": raise OSError("fixture")
    class Container:
        attrs={"State":{"OOMKilled":False}}
        removed=False
        def attach_socket(self,**kwargs): return Stream()
        def start(self): pass
        def wait(self,**kwargs): return {"StatusCode":0}
        def reload(self): pass
        def remove(self,**kwargs):
            self.removed=True
            if failure=="remove": raise OSError("fixture")
    container=Container()
    class Containers:
        def create(self,**kwargs): return container
    class Client: containers=Containers()
    image="sha256:"+"a"*64
    runner=Sandbox(Client(),{"python3":image});runner.qualified=True
    with pytest.raises(Unavailable,match="cleanup"):
        runner.execute("python3",image,"print(1)","",1000,128)
    assert container.removed and not runner.qualified
