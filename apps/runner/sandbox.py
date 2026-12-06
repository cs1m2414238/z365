"""Only the control plane talks to Docker. Candidate containers receive no daemon socket."""
import hashlib
import json
import select
import struct
import time
from dataclasses import dataclass

OUTPUT_LIMIT = 16384
PROTOCOL = "1"

@dataclass(frozen=True)
class Outcome:
    verdict: str
    stdout: str
    image: str
    protocol: str = PROTOCOL

class Unavailable(RuntimeError):
    pass

def read_exact(stream, length, deadline):
    result = bytearray()
    while len(result) < length:
        remaining = deadline - time.monotonic()
        if remaining <= 0 or not select.select([stream], [], [], remaining)[0]:
            raise TimeoutError()
        piece = stream.read(length - len(result))
        if not piece:
            if result:
                raise Unavailable("Truncated container stream")
            return None
        result.extend(piece)
    return bytes(result)

def capture(stream, deadline):
    """Docker's non-TTY framing is parsed outside the untrusted container."""
    out = bytearray()
    total = 0
    while True:
        header = read_exact(stream, 8, deadline)
        if header is None:
            return out.decode("utf-8", errors="replace")
        channel, length = header[0], struct.unpack(">I", header[4:])[0]
        if channel not in (1, 2) or length > OUTPUT_LIMIT or total + length > OUTPUT_LIMIT:
            raise OverflowError()
        payload = read_exact(stream, length, deadline) if length else b""
        if payload is None:
            raise Unavailable("Truncated container payload")
        total += length
        if channel == 1:
            out.extend(payload)

class Sandbox:
    def __init__(self, client, images):
        self.client = client
        self.images = images
        self.qualified = False
        self.qualification_id = ""
        self.runtime = "runsc"

    def inspect(self):
        info = self.client.info()
        if "runsc" not in info.get("Runtimes", {}):
            raise Unavailable("A gVisor runsc runtime is required; runc fallback is forbidden.")
        if info.get("OSType") != "linux":
            raise Unavailable("A dedicated Linux execution host is required.")
        if not self.images:
            raise Unavailable("No pinned sandbox images configured.")
        for language, image in self.images.items():
            if language not in ("python3", "javascript", "java21") or not image.startswith("sha256:") or len(image) != 71:
                raise Unavailable("Use trusted image digests, never tags.")
            config = self.client.images.get(image).attrs
            if config.get("Os") != "linux" or config.get("Config", {}).get("User") != "10001:10001":
                raise Unavailable("The trusted image must use Linux and UID/GID 10001.")
            labels = config.get("Config", {}).get("Labels", {})
            if labels.get("z365.sandbox.protocol") != PROTOCOL or labels.get("z365.sandbox.language") != language:
                raise Unavailable("Sandbox image protocol does not match.")
        return info

    def options(self, image, language, source, stdin, memory_mb):
        from docker.types import LogConfig, Ulimit
        return dict(
            image=image, command=["python3", "-I", "-B", "/opt/z365/launch.py", language],
            user="10001:10001", working_dir="/work", runtime="runsc",
            network_mode="none", read_only=True, cap_drop=["ALL"],
            security_opt=["no-new-privileges:true"], pids_limit=32,
            mem_limit=f"{memory_mb}m", memswap_limit=f"{memory_mb}m", nano_cpus=500_000_000,
            tmpfs={"/work":"rw,noexec,nosuid,nodev,size=16m,mode=1777",
                   "/tmp":"rw,noexec,nosuid,nodev,size=8m,mode=1777"},
            ulimits=[Ulimit(name="nofile", soft=64, hard=64),
                     Ulimit(name="core", soft=0, hard=0),
                     Ulimit(name="fsize", soft=8_388_608, hard=8_388_608)],
            environment={"Z365_SOURCE":source, "Z365_INPUT":stdin},
            labels={"z365.runner":"isolated-v1"}, log_config=LogConfig(type="none"),
            stdin_open=False, tty=False, stdout=True, stderr=True,
        )

    def execute(self, language, image, source, stdin, time_ms, memory_mb, qualification=False):
        if image != self.images.get(language) or (not qualification and not self.qualified):
            raise Unavailable("Image is not qualified.")
        container = None
        stream = None
        try:
            container = self.client.containers.create(**self.options(image,language,source,stdin,memory_mb))
            # Attach before starting: no initial output is lost and nothing is logged to disk.
            stream = container.attach_socket(params={"stdout":1,"stderr":1,"stream":1})
            container.start()
            deadline = time.monotonic() + time_ms / 1000
            try:
                stdout = capture(stream, deadline)
                code = container.wait(timeout=2)["StatusCode"]
                container.reload()
                oom = container.attrs.get("State", {}).get("OOMKilled", False)
                verdict = "MEMORY_LIMIT" if oom else "OK" if code == 0 else "COMPILE_ERROR" if code == 65 else "RUNTIME_ERROR"
                return Outcome(verdict,stdout,image)
            except TimeoutError:
                container.kill()
                return Outcome("TIME_LIMIT","",image)
            except OverflowError:
                container.kill()
                return Outcome("OUTPUT_LIMIT","",image)
        except (Unavailable, TimeoutError):
            raise
        except Exception as cause:
            raise Unavailable("Sandbox execution failed") from cause
        finally:
            clean = True
            if stream is not None:
                try:
                    stream.close()
                except Exception:
                    clean = False
            if container is not None:
                try:
                    container.remove(force=True, v=True)
                except Exception:
                    clean = False
            if not clean:
                self.qualified = False
                raise Unavailable("Sandbox cleanup could not be confirmed.")

    def qualify(self):
        """No grading is admitted until real accepted/error/limit/isolation fixtures pass."""
        self.qualified = False
        self.inspect()
        reports = {}
        for language, image in self.images.items():
            fixtures = qualification_fixtures(language)
            checks = []
            for name, source, stdin, expected, stdout, time_ms, memory in fixtures:
                result = self.execute(language,image,source,stdin,time_ms,memory,qualification=True)
                passed = result.verdict == expected and (stdout is None or result.stdout.strip() == stdout)
                checks.append({"name":name,"passed":passed})
            reports[language] = checks
        if not all(check["passed"] for checks in reports.values() for check in checks):
            raise Unavailable("Sandbox qualification failed.")
        manifest = json.dumps({"protocol":PROTOCOL,"runtime":"runsc","images":self.images,"checks":reports},sort_keys=True)
        self.qualification_id = hashlib.sha256(manifest.encode()).hexdigest()
        self.qualified = True
        return reports

def qualification_fixtures(language):
    # Infrastructure qualification is initially implemented only for Python.
    # Additional images are refused until equivalent adversarial fixtures exist.
    if language != "python3":
        raise Unavailable(f"{language} qualification fixtures are not yet implemented.")
    return [
        ("stdin and stdout", "import sys; print(sys.stdin.read().strip())","hello","OK","hello",2000,128),
        ("syntax error", "def broken(:","","COMPILE_ERROR",None,2000,128),
        ("runtime error", "raise RuntimeError('fixture')","","RUNTIME_ERROR",None,2000,128),
        ("wall deadline", "while True: pass","","TIME_LIMIT",None,300,128),
        ("output bound", "print('x'*100000)","","OUTPUT_LIMIT",None,2000,128),
        ("memory bound", "a=bytearray(512*1024*1024); print(len(a))","","MEMORY_LIMIT",None,2000,64),
        ("read-only root", "try:\n open('/escape','w').write('x')\n print('unsafe')\nexcept OSError:\n print('blocked')","","OK","blocked",2000,128),
        ("no daemon socket", "import os; print(os.path.exists('/var/run/docker.sock'))","","OK","False",2000,128),
        ("no network", "import socket\ntry:\n socket.create_connection(('1.1.1.1',80),timeout=.2)\n print('unsafe')\nexcept OSError:\n print('blocked')","","OK","blocked",2000,128),
        ("pid bound", "import os,time\nchildren=[]\ntry:\n for _ in range(100):\n  p=os.fork()\n  if p==0: time.sleep(20); os._exit(0)\n  children.append(p)\n print('unsafe',flush=True)\nexcept OSError:\n print('blocked',flush=True)\nfinally:\n for p in children: os.kill(p,9)\n for p in children: os.waitpid(p,0)","","OK","blocked",2000,128),
    ]
