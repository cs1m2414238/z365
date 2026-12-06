"""Trusted image entry point. Contains no tests, expected outputs or credentials."""
import os
import pathlib
import sys

language = sys.argv[1]
source = os.environ.pop("Z365_SOURCE")
stdin = os.environ.pop("Z365_INPUT")
if language != "python3":
    raise SystemExit(65)
try:
    compile(source, "/work/main.py", "exec")
except (SyntaxError, ValueError):
    raise SystemExit(65)
pathlib.Path("/work/main.py").write_text(source, encoding="utf-8")
pathlib.Path("/work/input").write_text(stdin, encoding="utf-8")
with open("/work/input", "rb") as input_file:
    os.dup2(input_file.fileno(), 0)
os.chdir("/work")
os.execve(sys.executable,[sys.executable,"-I","-B","/work/main.py"],{"PATH":"/usr/local/bin:/usr/bin:/bin","LANG":"C.UTF-8"})
