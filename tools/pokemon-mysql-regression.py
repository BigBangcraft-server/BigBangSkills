#!/usr/bin/env python3
"""Run the inherited MySQL contracts in a fresh network namespace and data dir."""
import os
from pathlib import Path
import socket
import sys
import subprocess as sp
import tempfile
import time

assert socket.if_nameindex() == [(1, "lo")]
startup_user = []
if os.geteuid() == 0:
    mapping = Path("/proc/self/uid_map").read_text().split()
    assert len(mapping) == 3 and mapping[0] == "0" and int(mapping[1]) > 0 and mapping[2] == "1"
    startup_user = ["--user=root"]
with tempfile.TemporaryDirectory(prefix="bbs-pokemon-mysql-") as folder:
    root = Path(folder)
    with socket.socket() as available:
        available.bind(("127.0.0.1", 0))
        port = available.getsockname()[1]
    data = root / "data"
    sock = root / "db.sock"
    init = root / "init.sql"
    init.write_text("CREATE DATABASE bbs_hml7;\n")
    sp.run(["mysqld", "--no-defaults", "--initialize-insecure", f"--datadir={data}",
           f"--log-error={root/'init.log'}"], check=True)
    proc = sp.Popen(["mysqld", "--no-defaults", f"--datadir={data}", f"--socket={sock}",
                     f"--pid-file={root/'db.pid'}", f"--log-error={root/'db.log'}",
                     f"--init-file={init}", "--mysqlx=OFF", "--innodb-buffer-pool-size=32M",
                     "--bind-address=127.0.0.1", f"--port={port}", "--skip-log-bin", *startup_user])
    try:
        for _ in range(120):
            assert proc.poll() is None
            if sock.exists():
                check = sp.run(["mysql", "--no-defaults", f"--socket={sock}", "-uroot",
                                "-NBe", "SELECT @@datadir"], capture_output=True, text=True)
                if check.returncode == 0 and Path(check.stdout.strip()) == data:
                    break
            time.sleep(.25)
        else:
            raise TimeoutError("Disposable MySQL did not become ready")
        env = {**os.environ, "BIGBANGSKILLS_MYSQL_JDBC_URL": f"jdbc:mysql://127.0.0.1:{port}/bbs_hml7",
               "BIGBANGSKILLS_MYSQL_USER": "root", "BIGBANGSKILLS_MYSQL_PASSWORD": "",
               "SKILLS_DISPOSABLE": "1"}
        if sys.argv[1:] == ["--runtime-crash-only"]:
            env["BBS_CRASH_PROBE_PRIVATE_MYSQL"] = env["BIGBANGSKILLS_MYSQL_JDBC_URL"]
            sp.run(["bash", "tools/test-runtime-crash.sh"], env=env, check=True)
            sys.exit(0)
        sp.run(["./gradlew", "--offline", "--no-daemon", "--max-workers=2",
                "-Pfabric_loader_version=0.20.1", "-Pfabric_api_version=0.116.19+1.21.1",
                ":persistence-sql:test", "--rerun"], env=env, check=True)
    finally:
        if proc.poll() is None:
            sp.run(["mysqladmin", "--no-defaults", f"--socket={sock}", "-uroot", "shutdown"],
                   check=True, timeout=20)
            proc.wait(timeout=30)
