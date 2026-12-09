#!/usr/bin/env bash
# EchoDesk launcher (macOS / Linux / Git Bash)
set -euo pipefail
cd "$(dirname "$0")"

# --- 1) 端口已被占用时先提示，避免启动后才报错 ---
if command -v lsof >/dev/null 2>&1 && lsof -i :8000 -sTCP:LISTEN >/dev/null 2>&1; then
    echo "[WARN] Port 8000 is already in use — another instance may be running." >&2
    echo "       Stop it first:  lsof -ti :8000 | xargs kill" >&2
fi

# --- 2) 没有可执行 jar（或用普通 jar）时编译 ---
need_build=0
if [ ! -f target/echodesk.jar ]; then
    need_build=1
elif ! grep -q "Main-Class" target/echodesk.jar 2>/dev/null; then
    need_build=1
fi

if [ "$need_build" = "1" ]; then
    echo "[1/2] Building jar ..."
    mvn -q -DskipTests clean package || {
        echo "Build failed. If it says 'Unable to rename ... echodesk.jar.original', stop the running app first." >&2
        exit 1
    }
fi

echo "[2/2] Starting EchoDesk on http://localhost:8000/"
exec java -jar target/echodesk.jar
