#!/usr/bin/env bash
# ============================================================
# 星汇商城 AI 智能客服 —— 本地演示一键启动
# 用法：bash scripts/demo-start.sh
#
# 为什么要有这个脚本：
#   本机 mvn 离线打包缺插件（maven-jar-plugin 没缓存），网络又慢，
#   所以直接把 target 里现成的 jar 解包成目录跑，静态演示页每次覆盖最新版。
#   依赖只用本机已有的 PostgreSQL 17 + Redis，不装新东西、不起 Docker。
# ============================================================
set -e

PROJ="$HOME/developer_app_testing/IDEA/xinghui-agent"
JAVA="$HOME/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home/bin/java"
RUN="$PROJ/.runtime"
PORT=8081

# PostgreSQL on macOS 必须显式给 locale，否则报
# "postmaster became multithreaded during startup"
export LC_ALL=en_US.UTF-8

# ---------- 1. PostgreSQL ----------
if ! pg_isready -h localhost -p 5432 >/dev/null 2>&1; then
  echo "→ 启动 PostgreSQL"
  pg_ctl -D /opt/homebrew/var/postgresql@17 \
         -l /opt/homebrew/var/postgresql@17/server.log start
  sleep 3
fi
pg_isready -h localhost -p 5432 >/dev/null 2>&1 && echo "✓ PostgreSQL 就绪"

# ---------- 2. Redis ----------
if ! redis-cli ping >/dev/null 2>&1; then
  echo "→ 启动 Redis"
  redis-server --daemonize yes --port 6379 --dir /opt/homebrew/var/db/redis
  sleep 1
fi
redis-cli ping >/dev/null 2>&1 && echo "✓ Redis 就绪"

# ---------- 3. 解包 jar + 同步最新演示页 ----------
if [ ! -d "$RUN/BOOT-INF" ]; then
  echo "→ 首次运行，解包 jar 到 $RUN"
  rm -rf "$RUN"
  mkdir -p "$RUN"
  (cd "$RUN" && unzip -q "$PROJ/target/yuexuan-agent-1.0.0.jar")
fi
# 用 target/classes 覆盖 jar 里的同名类与资源（改过代码后 mvn compile 即可生效）
if [ -d "$PROJ/target/classes" ]; then
  cp -R "$PROJ/target/classes/." "$RUN/BOOT-INF/classes/"
fi
mkdir -p "$RUN/BOOT-INF/classes/static"
cp "$PROJ/src/main/resources/static/index.html" "$RUN/BOOT-INF/classes/static/"
echo "✓ 演示页与最新编译产物已同步"

# ---------- 4. 大模型 Key（从 zshrc 读，不落盘、不进仓库） ----------
KEY=$(grep -m1 'DASHSCOPE_API_KEY=' "$HOME/.zshrc" 2>/dev/null \
      | sed 's/.*DASHSCOPE_API_KEY=//' | tr -d "\"' " || true)
if [ -z "$KEY" ]; then
  echo "✗ 没找到 DASHSCOPE_API_KEY，请先写到 ~/.zshrc"; exit 1
fi
export DASHSCOPE_API_KEY="$KEY"
echo "✓ DASHSCOPE_API_KEY 已注入（长度 ${#KEY}）"

# ---------- 5. 起服务 ----------
if lsof -nP -iTCP:$PORT -sTCP:LISTEN >/dev/null 2>&1; then
  echo "✗ 端口 $PORT 已被占用，先执行：pkill -f YuexuanAgentApplication"
  exit 1
fi
echo "→ 启动应用：http://localhost:$PORT"
cd "$RUN"
exec "$JAVA" -Djava.net.preferIPv4Stack=true \
             -Dspring.profiles.active=local \
             -cp "BOOT-INF/classes:BOOT-INF/lib/*" \
             com.yuexuan.agent.YuexuanAgentApplication
