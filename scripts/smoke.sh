#!/usr/bin/env bash
# =====================================================================
#  回声台 EchoDesk · 接口冒烟脚本
#  前置：服务已启动，且 users 表里存在 u1001 / u9001 两个账号（脚本用它们登录）
#  用法：bash scripts/smoke.sh          默认 http://127.0.0.1:8000
#        BASE=http://host:port/api/v1 bash scripts/smoke.sh
# =====================================================================
set -uo pipefail

BASE="${BASE:-http://127.0.0.1:8000/api/v1}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

PASS=0
FAIL=0
CODE=""
BODY=""

# 颜色：Git Bash 里正常显示；从 cmd 窗口经 smoke.bat 启动时会设 NO_COLOR=1 关掉，
# 否则那些窗口不认 ANSI 转义，会打印出 "\033[32m" 之类的乱码。
if [ -n "${NO_COLOR:-}" ]; then
    C_RST=''; C_GREEN=''; C_RED=''; C_BOLD=''
else
    C_RST=$'\033[0m'; C_GREEN=$'\033[32m'; C_RED=$'\033[31m'; C_BOLD=$'\033[1m'
fi
green() { printf '  %sPASS%s %s\n' "$C_GREEN" "$C_RST" "$*"; }
red()   { printf '  %sFAIL%s %s\n' "$C_RED" "$C_RST" "$*"; }
title() { printf '\n%s%s%s\n' "$C_BOLD" "$*" "$C_RST"; }

req() { # method path token body
    local method="$1" path="$2" token="${3:-}" body="${4:-}"
    local args=(-s -o body.json -w '%{http_code}' -X "$method" "$BASE$path")
    [ -n "$token" ] && args+=(-H "Authorization: Bearer $token")
    if [ -n "$body" ]; then
        # 请求体必须先落盘、再用 --data-binary 读回来，不能直接写进命令行：Windows 的
        # curl.exe 是原生程序，只能从 argv 拿到 ANSI 代码页（中文系统是 cp936）编码的字节，
        # 中文一旦放在命令行参数里就会被转成 GBK 发出去，服务端按 UTF-8 解析立刻报
        # Invalid UTF-8 middle byte。走文件则一个字节都不会被动。
        printf '%s' "$body" > "$TMP/req.json"
        args+=(-H 'Content-Type: application/json' --data-binary '@req.json')
    fi
    # 在 $TMP 里执行、文件全用相对路径，顺便避开 MSYS 对绝对路径的自动转换
    CODE="$(cd "$TMP" && curl "${args[@]}")"
    BODY="$(cat "$TMP/body.json" 2>/dev/null || true)"
}

expect() { # want description
    if [ "$CODE" = "$1" ]; then green "$2 (HTTP $CODE)"; PASS=$((PASS + 1))
    else red "$2 —— 期望 HTTP $1，实际 $CODE: $BODY"; FAIL=$((FAIL + 1)); fi
}

# 比 expect 更严：还要求响应体里的业务码一致。
# 只比对状态码时，"因为别的原因被拒"也会让断言蒙对——比如请求体解析失败同样返回 400，
# 会让一条本该验证业务规则的用例变成假通过。
expect_code() { # want_http want_code description
    if [ "$CODE" = "$1" ] && printf '%s' "$BODY" | grep -q "\"code\":\"$2\""; then
        green "$3 (HTTP $CODE, code=$2)"; PASS=$((PASS + 1))
    else
        red "$3 —— 期望 HTTP $1 且 code=$2，实际 $CODE: $BODY"; FAIL=$((FAIL + 1))
    fi
}

pick() { # json.path
    printf '%s' "$BODY" | python -c "
import sys, json
d = json.load(sys.stdin)
for key in sys.argv[1].split('.'):
    d = d[int(key)] if key.isdigit() else d[key]
print('' if d is None else d)
" "$1"
}

RID="smoke-$(date +%s)-$(printf '%04d' $RANDOM)"

title "1. 健康检查"
req GET "/healthz"
expect 200 "服务可达"
printf '      classifier=%s db=%s\n' "$(pick status 2>/dev/null || true)" "$(printf '%s' "$BODY" | python -c 'import sys,json;d=json.load(sys.stdin);print(d.get("db"),d.get("classifier"))' 2>/dev/null || echo '?')"

title "2. 员工登录并提交"
req POST "/auth/login" "" '{"user_id":"u1001"}'
expect 200 "员工 u1001 登录"
EMP_TOKEN="$(pick data.token)"

req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"$RID\",\"content\":\"OA 审批打不开，点提交就报 500，领导等着批，急\",\"source\":\"web\"}"
expect 201 "提交反馈"
TICKET_ID="$(pick data.ticket.id)"
printf '      分类=%s 置信度=%s 命中=%s\n' \
    "$(pick data.ticket.category_label)" \
    "$(pick data.ticket.category_confidence)" \
    "$(pick data.ticket.category_evidence)"

title "3. 幂等与校验"
req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"$RID\",\"content\":\"OA 审批打不开，点提交就报 500，领导等着批，急\"}"
expect 200 "同一 request_id 重复提交不新建"

req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"$RID\",\"content\":\"完全不同的另一句话\"}"
expect 409 "同 request_id 不同内容被拒绝"

req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"smoke-blank-00001\",\"content\":\"   \"}"
expect_code 422 CONTENT_EMPTY "纯空格内容被拒绝（业务码 CONTENT_EMPTY）"

# 规则是 8-64 位字母/数字/下划线/短横线，下面两个值分别在"长度"和"字符集"上越界。
# 注意别用 smoke-short 这类看着短、实际 11 位的值，它会合法通过。
req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"abc\",\"content\":\"测试\"}"
expect_code 400 INVALID_REQUEST_ID "request_id 过短被拒绝（3 位，要求 8-64 位）"

req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"smoke id!\",\"content\":\"测试\"}"
expect_code 400 INVALID_REQUEST_ID "request_id 含空格与特殊字符被拒绝"

req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"smoke-identity-01\",\"content\":\"我是一条反馈\",\"user_id\":\"u9001\",\"role\":\"agent\"}"
expect_code 400 INVALID_PARAM "请求体带身份字段被拒绝（业务码 INVALID_PARAM）"

title "4. 信息边界"
req GET "/tickets?scope=all" "$EMP_TOKEN"
expect 403 "员工请求全量列表被拒绝"

req GET "/tickets/$TICKET_ID" "$EMP_TOKEN"
expect 200 "员工可读自己的记录"

req GET "/tickets/$TICKET_ID" "$EMP_TOKEN"
INTERNAL_COUNT="$(printf '%s' "$BODY" | python -c 'import sys,json;d=json.load(sys.stdin);print(sum(1 for e in d["data"]["events"] if e["visibility"]=="internal"))')"
if [ "$INTERNAL_COUNT" = "0" ]; then green "员工看不到内部备注事件"; PASS=$((PASS + 1)); else red "员工不应看到 internal 事件，实际 $INTERNAL_COUNT 条"; FAIL=$((FAIL + 1)); fi

req GET "/auth/demo-accounts"
expect 200 "演示提示可访问"
SAMPLE_COUNT="$(printf '%s' "$BODY" | python -c 'import sys,json;d=json.load(sys.stdin);print(len(d["data"]["accounts"]))')"
if [ "$SAMPLE_COUNT" -le 2 ]; then
    green "登录提示不返回完整名册（仅 $SAMPLE_COUNT 个示例工号）"; PASS=$((PASS + 1))
else
    red "登录提示不应返回完整员工名册，实际返回 $SAMPLE_COUNT 条"; FAIL=$((FAIL + 1))
fi

title "5. 技术支持：认领"
req POST "/auth/login" "" '{"user_id":"u9001"}'
expect 200 "技术支持 u9001 登录"
AGT_TOKEN="$(pick data.token)"

req POST "/auth/login" "" '{"user_id":"u9002"}'
expect 200 "技术支持 u9002 登录"
AGT2_TOKEN="$(pick data.token)"

req GET "/tickets?scope=mine&page_size=10" "$AGT_TOKEN"
expect 200 "我的待办可查询（待认领 + 我处理的）"

req POST "/tickets/$TICKET_ID/claim" "$AGT_TOKEN"
expect 200 "认领成功"
CLAIM_STATUS="$(pick data.status)"
CLAIM_ASSIGNEE="$(pick data.assignee.user_id)"
if [ "$CLAIM_STATUS" = "pending" ] && [ "$CLAIM_ASSIGNEE" = "u9001" ]; then
    green "认领后是「待处理 · 已认领」：status=pending，处理人为本人"; PASS=$((PASS + 1))
else
    red "认领后应 status=pending 且 assignee=u9001，实际 status=$CLAIM_STATUS assignee=$CLAIM_ASSIGNEE"; FAIL=$((FAIL + 1))
fi
VERSION="$(pick data.version)"

req POST "/tickets/$TICKET_ID/claim" "$AGT2_TOKEN"
expect 409 "同一单被他人再次认领返回 409"

req PATCH "/tickets/$TICKET_ID/status" "$AGT2_TOKEN" '{"to_status":"in_progress","note":"","expected_version":'"$VERSION"'}'
expect 403 "非处理人改状态被拒绝"

req POST "/tickets/$TICKET_ID/notes" "$AGT2_TOKEN" '{"content":"非处理人尝试写备注"}'
expect 403 "非处理人加备注被拒绝"

req PATCH "/tickets/$TICKET_ID/category" "$AGT2_TOKEN" '{"category":"usage_question","reason":"非处理人尝试修改分类"}'
expect 403 "非处理人改分类被拒绝"

req POST "/tickets/$TICKET_ID/cancel" "$EMP_TOKEN"
expect 409 "已被认领后提交人不能撤销"

title "5.1 开始处理 → 完成 → 重新打开"
req PATCH "/tickets/$TICKET_ID/status" "$AGT_TOKEN" '{"to_status":"in_progress","note":"","expected_version":'"$VERSION"'}'
expect 200 "开始处理（待处理 → 处理中）"
VERSION="$(pick data.version)"

req PATCH "/tickets/$TICKET_ID/status" "$AGT_TOKEN" '{"to_status":"in_progress","note":"用旧版本号再改一次，应当失败","expected_version":'"$VERSION"'}'
expect 409 "旧版本号触发乐观锁冲突"

req PATCH "/tickets/$TICKET_ID/status" "$AGT_TOKEN" '{"to_status":"completed","note":"已重启服务并扩容，问题已恢复","expected_version":'"$VERSION"'}'
expect 200 "处理中 → 已完成"
VERSION="$(pick data.version)"

req PATCH "/tickets/$TICKET_ID/status" "$AGT_TOKEN" '{"to_status":"in_progress","note":"用户反馈仍有偶发报错，重新打开","expected_version":'"$VERSION"'}'
expect 200 "已完成后发现问题，重新打开"
VERSION="$(pick data.version)"

req PATCH "/tickets/$TICKET_ID/status" "$AGT_TOKEN" '{"to_status":"completed","note":"补充日志后确认修复，再次完成","expected_version":'"$VERSION"'}'
expect 200 "再次标记完成"
VERSION="$(pick data.version)"

title "5.2 放回未认领"
req POST "/tickets/$TICKET_ID/release" "$AGT2_TOKEN" '{"note":"非处理人尝试放回"}'
expect 403 "非处理人放回被拒绝"

req POST "/tickets/$TICKET_ID/release" "$AGT_TOKEN" '{"note":"缺少运维权限，放回等运维同事跟进","expected_version":'"$VERSION"'}'
expect 200 "处理人放回成功"
REL_STATUS="$(pick data.status)"
REL_ASSIGNEE="$(printf '%s' "$BODY" | python -c 'import sys,json;d=json.load(sys.stdin);print(d["data"]["assignee"] is None)')"

req GET "/tickets/$TICKET_ID" "$AGT_TOKEN"
RELEASED_COUNT="$(printf '%s' "$BODY" | python -c 'import sys,json;d=json.load(sys.stdin);print(sum(1 for e in d["data"]["events"] if e["event_type"]=="released"))')"
if [ "$REL_STATUS" = "pending" ] && [ "$REL_ASSIGNEE" = "True" ] && [ "$RELEASED_COUNT" -ge 1 ]; then
    green "放回后回到待处理、处理人清空，并写入 released 记录"; PASS=$((PASS + 1))
else
    red "放回结果不正确：status=$REL_STATUS assignee_null=$REL_ASSIGNEE released=$RELEASED_COUNT"; FAIL=$((FAIL + 1))
fi

req POST "/tickets/$TICKET_ID/claim" "$AGT2_TOKEN"
expect 200 "放回后其他人可以重新认领"
VERSION="$(pick data.version)"

req POST "/tickets/$TICKET_ID/claim" "$AGT_TOKEN"
expect 409 "原处理人不能直接抢回，需等对方放回"

title "5.3 认领后改分类与备注"
req PATCH "/tickets/$TICKET_ID/category" "$AGT2_TOKEN" '{"category":"usage_question","reason":"测试：原文更像是操作咨询而非系统故障"}'
expect 200 "处理人可以修正分类"

req POST "/tickets/$TICKET_ID/notes" "$AGT2_TOKEN" '{"content":"测试脚本写入的内部备注，提交者不可见"}'
expect 200 "处理人可以追加内部备注"

req GET "/stats/overview?range=7d" "$AGT_TOKEN"
expect 200 "技术支持查看统计"

title "6. 员工撤销"
req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"cancel-$RID\",\"content\":\"这条是测试撤销用的，提交后马上撤回\",\"source\":\"web\"}"
expect 201 "再提交一条用于撤销"
CANCEL_ID="$(pick data.ticket.id)"

req POST "/tickets/$CANCEL_ID/cancel" "$EMP_TOKEN"
expect 200 "未认领时提交人可撤销"
CANCEL_STATUS="$(pick data.status)"

req POST "/tickets/$CANCEL_ID/cancel" "$EMP_TOKEN"
expect 200 "重复撤销按幂等返回"

if [ "$CANCEL_STATUS" = "cancelled" ]; then
    green "撤销后状态为已取消"; PASS=$((PASS + 1))
else
    red "撤销后状态应为 cancelled，实际 $CANCEL_STATUS"; FAIL=$((FAIL + 1))
fi

title "7. 员工越权处理"
req POST "/tickets/$TICKET_ID/claim" "$EMP_TOKEN"
expect 403 "员工认领被拒绝"

req PATCH "/tickets/$TICKET_ID/status" "$EMP_TOKEN" '{"to_status":"completed","note":"员工尝试完成自己的工单","expected_version":1}'
expect 403 "员工改状态被拒绝"

req POST "/tickets/$TICKET_ID/cancel" "$AGT_TOKEN"
expect 404 "技术支持撤销他人提交的单返回 404"

title "8. 限流"
LIMITED=0
for i in $(seq 1 12); do
    req POST "/tickets" "$EMP_TOKEN" "{\"request_id\":\"smoke-rate-$RID-$i\",\"content\":\"限流测试第 $i 条\"}"
    [ "$CODE" = "429" ] && LIMITED=1
done
if [ "$LIMITED" = "1" ]; then green "连续提交触发 429 限流"; PASS=$((PASS + 1)); else red "未触发限流"; FAIL=$((FAIL + 1)); fi

printf '\n\033[1m结果：%d 通过，%d 失败\033[0m\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ] || exit 1
