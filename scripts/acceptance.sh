#!/usr/bin/env bash
# 验收用例脚本：覆盖正常流程、异常/边界、使用者与数据边界、并发、状态机。
# 前置：服务已启动，且库中存在 u1001 / u1002（员工）与 u9001 / u9002（技术支持）。
# 用法：bash scripts/acceptance.sh          默认 http://127.0.0.1:8000
#       BASE=http://ip:port bash scripts/acceptance.sh
set -uo pipefail

BASE=${BASE:-http://127.0.0.1:8000}
TMP=$(mktemp -d)
TMP_BASE=$(basename "$TMP")
# 相对路径删除，避免安全策略把带盘符的绝对路径判为越界
trap 'cd "$(dirname "$TMP")" 2>/dev/null && rm -rf "$TMP_BASE"' EXIT

if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
    G=$'\033[32m'; R=$'\033[31m'; D=$'\033[2m'; Z=$'\033[0m'
else
    G=''; R=''; D=''; Z=''
fi

PASS=0; FAIL=0
ok()  { PASS=$((PASS+1)); printf '  %sPASS%s  %s\n' "$G" "$Z" "$1"; }
bad() { FAIL=$((FAIL+1)); printf '  %sFAIL%s  %s\n       期望 %s，实际 HTTP %s · %s\n' "$R" "$Z" "$1" "$2" "$CODE" "$(printf '%s' "$BODY" | cut -c1-160)"; }

CODE=''; BODY=''
http() {
    local m=$1 p=$2 b=${3:-} j=$4
    if [ -n "$b" ]; then
        printf '%s' "$b" > "$TMP/req.json"
        CODE=$(curl -sS -o "$TMP/resp.json" -w '%{http_code}' -X "$m" "$BASE$p" \
            -H 'Content-Type: application/json; charset=utf-8' \
            -b "$j" -c "$j" --data-binary @"$TMP/req.json")
    else
        CODE=$(curl -sS -o "$TMP/resp.json" -w '%{http_code}' -X "$m" "$BASE$p" -b "$j" -c "$j")
    fi
    BODY=$(cat "$TMP/resp.json")
}

expect() { # 描述 期望码 期望内容(正则)
    if [ "$CODE" = "$2" ] && printf '%s' "$BODY" | grep -Eq "$3"; then ok "$1"; else bad "$1" "HTTP $2 且匹配 $3"; fi
}

pick() { printf '%s' "$BODY" | grep -o "$1" | head -1 | grep -o '[0-9A-Za-z_]*$'; }

login() { # 工号 返回 cookie 文件路径
    local jar="$TMP/$1.jar"
    http POST /api/v1/auth/login "{\"user_id\":\"$1\"}" "$jar"
    printf '%s' "$jar"
}

echo "== 0. 健康检查与登录 =="
http GET /api/v1/healthz '' "$TMP/none.jar"
expect "健康检查可用（db=ok）" 200 '"db": *"ok"'

EMP=$(login u1001); EMP2=$(login u1002); A1=$(login u9001); A2=$(login u9002)
http GET /api/v1/auth/me '' "$EMP"
expect "员工登录后可读取本人身份" 200 '"role": *"employee"'

STAMP=$(date +%m%d%H%M%S)
RID="ACC-$STAMP-C1"

echo
echo "== 1. 正常流程：提交 → 认领 → 处理 → 完成 =="
http POST /api/v1/tickets \
    "{\"request_id\":\"$RID\",\"content\":\"登录飞书时一直提示验证码错误，重置密码也没用\",\"source\":\"web\"}" "$EMP"
expect "员工提交反馈返回 201" 201 '"status": *"pending"'
TID=$(pick '"id": *[0-9]*')
echo "        ${D}id=$TID 分类=$(printf '%s' "$BODY" | grep -o '"category": *"[a-z_]*"' | head -1 | grep -o '[a-z_]*"$' | tr -d '"')（source=$(printf '%s' "$BODY" | grep -o '"category_source": *"[a-z]*"' | head -1 | grep -o '[a-z]*"$' | tr -d '"')）${Z}"

http POST "/api/v1/tickets/$TID/claim" '' "$A1"
expect "技术员认领成功，状态仍为待处理" 200 '"status": *"pending"'
V=$(pick '"version": *[0-9]*')

http PATCH "/api/v1/tickets/$TID/status" \
    "{\"to_status\":\"in_progress\",\"note\":\"开始排查账号状态\",\"expected_version\":$V}" "$A1"
expect "认领人可开始处理" 200 '"status": *"in_progress"'
V=$(pick '"version": *[0-9]*')

http PATCH "/api/v1/tickets/$TID/status" \
    "{\"to_status\":\"completed\",\"note\":\"清理缓存后恢复正常\",\"expected_version\":$V}" "$A1"
expect "认领人可标记完成" 200 '"status": *"completed"'

http GET "/api/v1/tickets/$TID" '' "$EMP"
EV=$(printf '%s' "$BODY" | grep -o '"event_type"' | wc -l | tr -d ' ')
if [ "$CODE" = "200" ] && [ "$EV" = "4" ]; then ok "员工可见完整事件流（created/claimed/status_changed×2）"; else bad "员工可见完整事件流，应为 4 条" "HTTP 200 且 4 条事件"; fi

echo
echo "== 2. 幂等与冲突 =="
http POST /api/v1/tickets \
    "{\"request_id\":\"$RID\",\"content\":\"登录飞书时一直提示验证码错误，重置密码也没用\",\"source\":\"web\"}" "$EMP"
expect "同 request_id 同内容重复提交：200 且标记 deduplicated" 200 '"deduplicated": *true'

http POST /api/v1/tickets \
    "{\"request_id\":\"$RID\",\"content\":\"这次是另一件完全不同的事\",\"source\":\"web\"}" "$EMP"
expect "同 request_id 不同内容：409 冲突" 409 '"code": *"REQUEST_ID_CONFLICT"'

echo
echo "== 3. 输入边界 =="
http POST /api/v1/tickets "{\"request_id\":\"ACC-$STAMP-BLANK\",\"content\":\"     \",\"source\":\"web\"}" "$EMP"
expect "纯空格内容被拒绝（422）" 422 '"code": *"CONTENT_EMPTY"'

http POST /api/v1/tickets "{\"request_id\":\"abc\",\"content\":\"正常内容\",\"source\":\"web\"}" "$EMP"
expect "request_id 过短被拒绝（400）" 400 '"code": *"INVALID_REQUEST_ID"'

http POST /api/v1/tickets \
    "{\"request_id\":\"ACC-$STAMP-INJECT\",\"content\":\"正常内容\",\"source\":\"web\",\"user_id\":\"u9001\"}" "$EMP"
expect "请求体夹带身份字段被拒绝（400）" 400 '身份字段'

echo
echo "== 4. 使用者边界 =="
http GET '/api/v1/tickets?scope=all' '' "$EMP"
expect "员工请求全量视图：403" 403 '"code": *"FORBIDDEN_ROLE"'

http POST "/api/v1/tickets/$TID/claim" '' "$EMP"
expect "员工调用认领接口：403" 403 '"code": *"FORBIDDEN_ROLE"'

http POST /api/v1/tickets \
    "{\"request_id\":\"ACC-$STAMP-OTHER\",\"content\":\"打印机卡纸了，取不出来\",\"source\":\"web\"}" "$EMP2"
OTHER=$(pick '"id": *[0-9]*')
http GET "/api/v1/tickets/$OTHER" '' "$EMP"
expect "员工访问他人记录：404（不暴露存在性）" 404 '"code": *"TICKET_NOT_FOUND"'

http GET '/api/v1/tickets?page_size=100' '' "$EMP"
if [ "$CODE" = "200" ] && ! printf '%s' "$BODY" | grep -q '"user_id": *"u1002"'; then
    ok "员工列表只含本人记录"
else bad "员工列表不含他人记录" "HTTP 200 且无 u1002"; fi

echo
echo "== 5. 数据边界：内部备注 =="
http POST "/api/v1/tickets/$TID/notes" '{"content":"内部备注：该用户此前报过同样问题，注意客户端缓存"}' "$A1"
expect "技术员可追加内部备注" 200 '"code": *"OK"'

http GET "/api/v1/tickets/$TID" '' "$A1"
AG=$(printf '%s' "$BODY" | grep -o '"event_type"' | wc -l | tr -d ' ')
http GET "/api/v1/tickets/$TID" '' "$EMP"
EMPEV=$(printf '%s' "$BODY" | grep -o '"event_type"' | wc -l | tr -d ' ')
NOTE=$(printf '%s' "$BODY" | grep -c '"event_type": *"note"' | tr -d ' ')
if [ "$AG" -gt "$EMPEV" ] && [ "$NOTE" = "0" ]; then
    ok "内部备注对员工不可见（技术员 $AG 条 / 员工 $EMPEV 条）"
else bad "内部备注对员工不可见" "技术员事件数 > 员工且员工无 note"; fi

echo
echo "== 6. 并发认领 =="
http POST /api/v1/tickets \
    "{\"request_id\":\"ACC-$STAMP-RACE\",\"content\":\"会议室投影仪连不上，下午要用\",\"source\":\"web\"}" "$EMP2"
RACE=$(pick '"id": *[0-9]*')
printf '%s' '' > "$TMP/race1" ; printf '%s' '' > "$TMP/race2"
curl -sS -o "$TMP/r1.json" -w '%{http_code}' -X POST "$BASE/api/v1/tickets/$RACE/claim" -b "$A1" -c "$A1" > "$TMP/race1" &
P1=$!
curl -sS -o "$TMP/r2.json" -w '%{http_code}' -X POST "$BASE/api/v1/tickets/$RACE/claim" -b "$A2" -c "$A2" > "$TMP/race2" &
P2=$!
wait $P1 $P2
C1=$(cat "$TMP/race1"); C2=$(cat "$TMP/race2")
if { [ "$C1" = "200" ] && [ "$C2" = "409" ]; } || { [ "$C1" = "409" ] && [ "$C2" = "200" ]; }; then
    ok "两人同时认领：一人成功，一人 409（$C1 / $C2）"
else bad "并发认领应一成一败" "200 与 409 各一次（实际 $C1 / $C2）"; fi

echo
echo "== 7. 状态机：撤销的边界 =="
http POST "/api/v1/tickets/$RACE/cancel" '' "$EMP2"
expect "已被认领的记录不可撤销：409" 409 '"code": *"INVALID_TRANSITION"'

http POST /api/v1/tickets \
    "{\"request_id\":\"ACC-$STAMP-CANCEL\",\"content\":\"想问下报销单在哪里提交\",\"source\":\"web\"}" "$EMP2"
MINE=$(pick '"id": *[0-9]*')
http POST "/api/v1/tickets/$MINE/cancel" '' "$EMP2"
expect "本人未认领的记录可撤销" 200 '"status": *"cancelled"'

echo
printf '结果：%s%d 通过%s，%s%d 失败%s\n' "$G" "$PASS" "$Z" "$R" "$FAIL" "$Z"
[ "$FAIL" -eq 0 ] || exit 1
