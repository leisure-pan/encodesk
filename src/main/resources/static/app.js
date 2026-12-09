/* ============================================================
   回声台 EchoDesk · 前端逻辑（原生 JS，无构建步骤）
   与后端同包部署：页面由 Spring Boot 静态资源提供，接口在 /api/v1
   ============================================================ */
(function () {
    'use strict';

    var app = document.getElementById('app');
    var modalRoot = document.getElementById('modalRoot');
    var toastWrap = document.getElementById('toastWrap');

    var state = {
        me: null,
        dict: null,
        pendingRequestId: null,
        detail: null,
        page: 1,
        filters: { scope: 'mine', status: '', category: '', keyword: '', review: false }
    };

    /* ---------------- 基础工具 ---------------- */

    function esc(value) {
        return String(value === null || value === undefined ? '' : value)
            .replace(/[&<>"']/g, function (c) {
                return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c];
            });
    }

    function dictLabel(group, value) {
        if (state.dict && state.dict[group]) {
            for (var i = 0; i < state.dict[group].length; i++) {
                if (state.dict[group][i].value === value) {
                    return state.dict[group][i].label;
                }
            }
        }
        return value;
    }

    function statusLabel(code) {
        return dictLabel('statuses', code);
    }

    function sourceLabel(code) {
        var map = {rule: '规则命中', model: '模型判定', manual: '人工修正', fallback: '降级为待确认'};
        return map[code] || code || '—';
    }

    function pad(n) {
        return n < 10 ? '0' + n : String(n);
    }

    function fmt(iso) {
        if (!iso) return '—';
        var d = new Date(iso);
        if (isNaN(d.getTime())) return iso;
        return pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes());
    }

    function fmtFull(iso) {
        if (!iso) return '—';
        var d = new Date(iso);
        if (isNaN(d.getTime())) return iso;
        return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' +
            pad(d.getHours()) + ':' + pad(d.getMinutes()) + ':' + pad(d.getSeconds());
    }

    function ago(iso) {
        if (!iso) return '';
        var diff = Date.now() - new Date(iso).getTime();
        if (isNaN(diff) || diff < 0) return fmt(iso);
        var minute = 60000, hour = 60 * minute, day = 24 * hour;
        if (diff < minute) return '刚刚';
        if (diff < hour) return Math.floor(diff / minute) + ' 分钟前';
        if (diff < day) return Math.floor(diff / hour) + ' 小时前';
        if (diff < 7 * day) return Math.floor(diff / day) + ' 天前';
        return fmt(iso);
    }

    function newRequestId() {
        return 'req-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10);
    }

    function toast(message, kind) {
        var el = document.createElement('div');
        el.className = 'toast ' + (kind || 'ok');
        el.textContent = message;
        toastWrap.appendChild(el);
        setTimeout(function () {
            el.style.opacity = '0';
            el.style.transform = 'translateY(-6px)';
        }, 2600);
        setTimeout(function () {
            if (el.parentNode) el.parentNode.removeChild(el);
        }, 3100);
    }

    async function api(path, options) {
        var opts = Object.assign({credentials: 'same-origin'}, options || {});
        if (opts.body && typeof opts.body !== 'string') {
            opts.body = JSON.stringify(opts.body);
        }
        opts.headers = Object.assign({'Content-Type': 'application/json'}, options && options.headers ? options.headers : {});
        var res = await fetch('/api/v1' + path, opts);
        var payload = null;
        try {
            payload = await res.json();
        } catch (e) {
            payload = null;
        }
        if (!res.ok) {
            var err = new Error((payload && payload.message) || ('请求失败（HTTP ' + res.status + '）'));
            err.code = payload && payload.code;
            err.details = payload && payload.details;
            throw err;
        }
        return payload ? payload.data : null;
    }

    /* ---------------- 应用启动 ---------------- */

    async function boot() {
        try {
            state.me = await api('/auth/me');
            state.dict = await api('/meta/dictionaries');
            renderApp();
        } catch (e) {
            try {
                state.dict = await api('/meta/dictionaries');
            } catch (ignored) {
                /* 字典拿不到时前端有内置兜底文案 */
            }
            renderLogin();
        }
    }

    /* ---------------- 登录页 ---------------- */

    async function renderLogin() {
        var summary = { counts: {}, accounts: [] };
        try {
            summary = (await api('/auth/demo-accounts')) || summary;
        } catch (e) {
            /* 提示信息拿不到不影响登录本身 */
        }
        var counts = summary.counts || {};
        var samples = summary.accounts || [];
        var total = (counts.employee || 0) + (counts.agent || 0);

        var hint = total
            ? '演示账号：' + samples.map(function (a) {
                return '<b>' + esc(a.user_id) + '</b>（' + (a.role === 'agent' ? '技术支持' : '员工') + '）';
            }).join(' · ') + '<br/>共 ' + total + ' 个账号'
            : '未检测到账号数据，请先向 <b>users</b> 表写入账号后再登录';

        app.innerHTML =
            '<div class="login">' +
            '  <section class="login-brand">' +
            '    <div class="brand-head"><div class="brand-mark">回</div>' +
            '      <div class="brand-name">回声台<small>EchoDesk</small></div></div>' +
            '    <h1 class="brand-title">每一句反馈，<br/>都<em>应该有回响</em>。</h1>' +
            '    <p class="brand-tag">内部问题登记与跟踪 · 从一句话到处理完成</p>' +
            '    <ul class="brand-points">' +
            '      <li><span class="dot">01</span><span><b>一句话提交</b><br/>原文完整保留，重复提交不会重复建单</span></li>' +
            '      <li><span class="dot">02</span><span><b>自动归类</b><br/>规则优先，判不了就交给人，不猜</span></li>' +
            '      <li><span class="dot">03</span><span><b>进度可见</b><br/>待处理 → 处理中 → 已完成，全程留痕</span></li>' +
            '    </ul>' +
            '    <div class="brand-foot">演示环境 · 输入工号即可进入 · 页面不展示员工名册</div>' +
            '  </section>' +
            '  <section class="login-panel">' +
            '    <div class="panel-head"><h2>登录</h2><p>输入工号进入；角色与可见范围由后端按工号判定</p></div>' +
            '    <form class="login-form" id="login-form" autocomplete="off">' +
            '      <label class="field"><span>工号</span>' +
            '        <input id="login-id" type="text" name="user_id" placeholder="例如 u1001" maxlength="32" spellcheck="false"/>' +
            '      </label>' +
            '      <p class="login-error" id="login-error" hidden></p>' +
            '      <button class="btn btn-primary btn-block" id="login-submit" type="submit">进入回声台</button>' +
            '      <p class="login-hint">' + hint + '</p>' +
            '    </form>' +
            '  </section>' +
            '</div>';

        var form = document.getElementById('login-form');
        var input = document.getElementById('login-id');
        if (input) {
            input.focus();
            input.oninput = hideLoginError;
        }
        if (form) {
            form.onsubmit = function (ev) {
                ev.preventDefault();
                var value = (input.value || '').trim();
                if (!value) {
                    showLoginError('请输入工号');
                    input.focus();
                    return;
                }
                login(value);
            };
        }
    }

    function showLoginError(message) {
        var box = document.getElementById('login-error');
        if (!box) return;
        box.textContent = message;
        box.hidden = false;
    }

    function hideLoginError() {
        var box = document.getElementById('login-error');
        if (box) box.hidden = true;
    }

    async function login(userId) {
        var btn = document.getElementById('login-submit');
        if (btn) {
            btn.disabled = true;
            btn.textContent = '正在进入…';
        }
        try {
            await api('/auth/login', {method: 'POST', body: {user_id: userId}});
            state.me = await api('/auth/me');
            if (!state.dict) state.dict = await api('/meta/dictionaries');
            renderApp();
            toast('已登录：' + state.me.user.name);
        } catch (e) {
            showLoginError(e.message);
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.textContent = '进入回声台';
            }
        }
    }

    async function logout() {
        try {
            await api('/auth/logout', {method: 'POST'});
        } catch (ignored) {
            /* 会话已失效也要回到登录页 */
        }
        state.me = null;
        state.detail = null;
        state.pendingRequestId = null;
        renderLogin();
    }

    /* ---------------- 主框架 ---------------- */

    function renderApp() {
        var user = state.me.user;
        var isAgent = user.role === 'agent' || user.role === 'admin';
        app.innerHTML =
            '<header class="topbar">' +
            '  <div class="brand-mark">回</div>' +
            '  <div class="brand-name">回声台<small>ECHODESK</small></div>' +
            '  <span class="env-tag">内部试用</span>' +
            '  <div class="spacer"></div>' +
            '  <div class="userchip">' +
            '    <span class="avatar ' + (isAgent ? 'agent' : '') + '">' + esc(user.name.slice(0, 1)) + '</span>' +
            '    <span class="who">' + esc(user.name) + '<span>' + esc(user.dept) + ' · ' + (isAgent ? '技术支持' : '员工') + '</span></span>' +
            '  </div>' +
            '  <button class="btn btn-sm" id="logoutBtn">退出</button>' +
            '</header>' +
            '<main class="shell" id="main"></main>';

        document.getElementById('logoutBtn').onclick = logout;

        var main = document.getElementById('main');
        main.addEventListener('click', onMainClick);

        if (isAgent) {
            renderAgent(main);
        } else {
            renderEmployee(main);
        }
    }

    function onMainClick(event) {
        var claimBtn = event.target.closest('[data-claim]');
        if (claimBtn) {
            event.stopPropagation();
            doClaim(Number(claimBtn.getAttribute('data-claim')));
            return;
        }
        var actionBtn = event.target.closest('[data-act]');
        if (actionBtn) {
            handleAction(actionBtn.getAttribute('data-act'));
            return;
        }
        var openEl = event.target.closest('[data-open]');
        if (openEl) {
            openDetail(Number(openEl.getAttribute('data-open')));
            return;
        }
        if (event.target.closest('[data-close]')) {
            toggleDrawer(false);
            return;
        }
        if (event.target.classList && event.target.classList.contains('mask')) {
            toggleDrawer(false);
        }
    }

    /* ---------------- 员工视图 ---------------- */

    function renderEmployee(main) {
        main.innerHTML =
            '<div class="page-head"><h1>你好，' + esc(state.me.user.name) + '</h1>' +
            '  <p>遇到问题、想开权限、有新想法，写在这里就行</p></div>' +
            '<div class="grid-2">' +
            '  <section class="card">' +
            '    <div class="card-head"><h3>提交反馈</h3><div class="spacer"></div>' +
            '      <span class="pill neutral">原文完整保留</span></div>' +
            '    <div class="card-body">' +
            '      <label class="field-label" for="contentInput">发生了什么' +
            '        <span class="hint">写清现象和影响，更容易被快速处理</span></label>' +
            '      <textarea id="contentInput" maxlength="2000" placeholder="例如：OA 审批打不开，点提交就报 500，领导等着批，急"></textarea>' +
            '      <div class="counter"><span id="counterText">0 / 2000</span>' +
            '        <span>提交后自动归类，判定不了会转人工确认</span></div>' +
            '      <button class="btn btn-primary btn-block" id="submitBtn" style="margin-top:14px">提交反馈</button>' +
            '      <div id="submitResult"></div>' +
            '    </div>' +
            '  </section>' +
            '  <section>' +
            '    <div class="card-head" style="padding:0 0 12px;border:0"><h3>我的反馈</h3>' +
            '      <div class="spacer"></div><span class="muted" id="myCount"></span></div>' +
            '    <div class="ticket-list" id="ticketList"><div class="skeleton"></div><div class="skeleton"></div></div>' +
            '  </section>' +
            '</div>' +
            '<div class="mask" id="mask"></div><aside class="drawer" id="drawer"></aside>';

        var input = document.getElementById('contentInput');
        var counter = document.getElementById('counterText');
        input.addEventListener('input', function () {
            updateCounter();
        });
        document.getElementById('submitBtn').onclick = submitTicket;
        updateCounter();
        loadMyList();
    }

    function updateCounter() {
        var input = document.getElementById('contentInput');
        var counter = document.getElementById('counterText');
        if (!input || !counter) return;
        var length = input.value.trim().length;
        counter.textContent = length + ' / 2000';
        counter.className = length > 2000 ? 'over' : '';
    }

    async function loadMyList() {
        var listEl = document.getElementById('ticketList');
        if (!listEl) return;
        try {
            var page = await api('/tickets?scope=mine&page=1&page_size=50');
            var countEl = document.getElementById('myCount');
            if (countEl) countEl.textContent = '共 ' + page.total + ' 条';
            if (!page.items.length) {
                listEl.innerHTML = '<div class="empty"><strong>还没有提交过反馈</strong>左侧写一句就可以提交，进度会显示在这里</div>';
                return;
            }
            listEl.innerHTML = page.items.map(function (t) {
                return ticketHtml(t, false);
            }).join('');
        } catch (e) {
            listEl.innerHTML = '<div class="empty"><strong>列表加载失败</strong>' + esc(e.message) + '</div>';
        }
    }

    async function submitTicket() {
        var input = document.getElementById('contentInput');
        var button = document.getElementById('submitBtn');
        var content = input.value;
        if (!content.trim()) {
            toast('写点什么再提交吧', 'err');
            input.focus();
            return;
        }
        // 同一份草稿在成功前始终复用同一个 request_id，重试不会产生两条记录
        if (!state.pendingRequestId) {
            state.pendingRequestId = newRequestId();
        }
        button.disabled = true;
        button.textContent = '提交中…';
        try {
            var result = await api('/tickets', {
                method: 'POST',
                body: {request_id: state.pendingRequestId, content: content, source: 'web'}
            });
            state.pendingRequestId = null;
            input.value = '';
            updateCounter();
            renderSubmitResult(result);
            await loadMyList();
        } catch (e) {
            toast(e.message, 'err');
        } finally {
            button.disabled = false;
            button.textContent = '提交反馈';
        }
    }

    function renderSubmitResult(result) {
        var t = result.ticket;
        var box = document.getElementById('submitResult');
        var percent = t.category_confidence === null || t.category_confidence === undefined
            ? null : Math.round(t.category_confidence * 100);
        var evidence = (t.category_evidence || []).map(function (item) {
            return '<span class="chip">' + esc(item) + '</span>';
        }).join('');

        box.innerHTML =
            '<div class="result-card">' +
            '  <div class="result-head">' +
            '    <span class="pill ' + t.status + '">' + esc(t.status_label) + '</span>' +
            '    <span class="pill cat-' + t.category + '">' + esc(t.category_label) + '</span>' +
            '    <span class="muted">' + (result.deduplicated ? '已存在，未重复建单' : '已记录') + '</span>' +
            '    <span class="mono">#' + t.id + '</span>' +
            '  </div>' +
            (t.needs_review
                ? '<p class="muted" style="margin-top:8px;font-size:12.5px">信息还不够明确，已转人工确认类型，技术支持看到后会归类。</p>'
                : '') +
            (percent !== null
                ? '<div class="confidence"><div class="cap"><span>系统判定把握</span><span>' + percent + '%</span></div>' +
                  '<div class="bar"><i style="width:' + percent + '%"></i></div></div>'
                : '') +
            (evidence ? '<div class="evidence"><span class="label">依据原文</span>' + evidence + '</div>' : '') +
            '  <div style="margin-top:10px"><button class="btn btn-sm" data-open="' + t.id + '">查看详情</button></div>' +
            '</div>';
    }

    /* ---------------- 技术视图 ---------------- */

    function renderAgent(main) {
        main.innerHTML =
            '<div class="page-head"><h1>处理台</h1><p>全部反馈 · 认领后开始处理，过程自动留痕</p></div>' +
            '<div class="kpi-row" id="kpis">' +
            '  <div class="skeleton" style="height:82px"></div><div class="skeleton" style="height:82px"></div>' +
            '  <div class="skeleton" style="height:82px"></div><div class="skeleton" style="height:82px"></div>' +
            '</div>' +
            '<div class="toolbar">' +
            '  <div class="seg" id="scopeSeg">' +
            '    <button data-scope="mine" class="active">我的待办</button>' +
            '    <button data-scope="all">全部</button>' +
            '  </div>' +
            '  <div class="seg" id="statusSeg">' +
            '    <button data-status="" class="active">全部状态</button>' +
            '    <button data-status="pending">待处理</button>' +
            '    <button data-status="in_progress">处理中</button>' +
            '    <button data-status="completed">已完成</button>' +
            '  </div>' +
            '  <select id="catSelect"><option value="">全部分类</option>' + categoryOptions() + '</select>' +
            '  <label class="check"><input type="checkbox" id="reviewCheck"/> 仅看待确认</label>' +
            '  <div class="search"><input type="text" id="kwInput" placeholder="搜索原文关键词"/></div>' +
            '  <button class="btn btn-sm" id="refreshBtn">刷新</button>' +
            '</div>' +
            '<div class="ticket-list" id="ticketList"><div class="skeleton"></div><div class="skeleton"></div></div>' +
            '<div class="pager" id="pager"></div>' +
            '<div class="mask" id="mask"></div><aside class="drawer" id="drawer"></aside>';

        bindAgentFilters();
        loadStats();
        loadAgentList(1);
    }

    function categoryOptions() {
        var categories = state.dict && state.dict.categories ? state.dict.categories : [
            {value: 'system_fault', label: '系统故障'},
            {value: 'permission_request', label: '权限申请'},
            {value: 'feature_request', label: '功能建议'},
            {value: 'usage_question', label: '使用咨询'},
            {value: 'to_be_confirmed', label: '待确认'}
        ];
        return categories.map(function (c) {
            return '<option value="' + esc(c.value) + '">' + esc(c.label) + '</option>';
        }).join('');
    }

    function bindAgentFilters() {
        var scopeSeg = document.getElementById('scopeSeg');
        scopeSeg.querySelectorAll('button').forEach(function (btn) {
            btn.onclick = function () {
                state.filters.scope = btn.getAttribute('data-scope');
                scopeSeg.querySelectorAll('button').forEach(function (b) {
                    b.classList.toggle('active', b === btn);
                });
                loadAgentList(1);
            };
        });

        var statusSeg = document.getElementById('statusSeg');
        statusSeg.querySelectorAll('button').forEach(function (btn) {
            btn.onclick = function () {
                state.filters.status = btn.getAttribute('data-status');
                statusSeg.querySelectorAll('button').forEach(function (b) {
                    b.classList.toggle('active', b === btn);
                });
                loadAgentList(1);
            };
        });

        document.getElementById('catSelect').onchange = function (event) {
            state.filters.category = event.target.value;
            loadAgentList(1);
        };
        document.getElementById('reviewCheck').onchange = function (event) {
            state.filters.review = event.target.checked;
            loadAgentList(1);
        };

        var keywordInput = document.getElementById('kwInput');
        var timer = null;
        keywordInput.addEventListener('input', function () {
            if (timer) clearTimeout(timer);
            timer = setTimeout(function () {
                state.filters.keyword = keywordInput.value.trim();
                loadAgentList(1);
            }, 320);
        });
        keywordInput.addEventListener('keydown', function (event) {
            if (event.key === 'Enter') {
                state.filters.keyword = keywordInput.value.trim();
                loadAgentList(1);
            }
        });

        document.getElementById('refreshBtn').onclick = function () {
            loadAgentList(state.page);
            loadStats();
            toast('已刷新');
        };
    }

    function agentQuery(page) {
        var f = state.filters;
        var params = new URLSearchParams();
        // mine = 池子里待认领的 + 我名下的，范围由服务端计算，前端不再拼 assignee
        params.set('scope', f.scope === 'mine' ? 'mine' : 'all');
        params.set('page', String(page));
        params.set('page_size', '20');
        if (f.status) params.append('status', f.status);
        if (f.category) params.append('category', f.category);
        if (f.keyword) params.set('keyword', f.keyword);
        if (f.review) params.set('needs_review', 'true');
        return '/tickets?' + params.toString();
    }

    async function loadAgentList(page) {
        var listEl = document.getElementById('ticketList');
        if (!listEl) return;
        try {
            var data = await api(agentQuery(page));
            state.page = data.page;
            if (!data.items.length) {
                listEl.innerHTML = '<div class="empty"><strong>没有符合条件的反馈</strong>换个筛选条件试试</div>';
                renderPager(null);
                return;
            }
            listEl.innerHTML = data.items.map(function (t) {
                return ticketHtml(t, true);
            }).join('');
            renderPager(data);
        } catch (e) {
            listEl.innerHTML = '<div class="empty"><strong>加载失败</strong>' + esc(e.message) + '</div>';
            renderPager(null);
        }
    }

    function renderPager(data) {
        var pager = document.getElementById('pager');
        if (!pager) return;
        if (!data) {
            pager.innerHTML = '';
            return;
        }
        pager.innerHTML =
            '<button class="btn btn-sm" data-page="' + (data.page - 1) + '"' + (data.page <= 1 ? ' disabled' : '') + '>上一页</button>' +
            '<span>第 ' + data.page + ' 页 · 共 ' + data.total + ' 条</span>' +
            '<button class="btn btn-sm" data-page="' + (data.page + 1) + '"' + (data.has_next ? '' : ' disabled') + '>下一页</button>';
        pager.querySelectorAll('[data-page]').forEach(function (btn) {
            btn.onclick = function () {
                loadAgentList(Number(btn.getAttribute('data-page')));
            };
        });
    }

    async function loadStats() {
        var kpis = document.getElementById('kpis');
        if (!kpis) return;
        try {
            var s = await api('/stats/overview?range=7d');
            var pending = s.by_status.pending || 0;
            var inProgress = s.by_status.in_progress || 0;
            var completed = s.by_status.completed || 0;
            kpis.innerHTML =
                '<div class="kpi"><div class="k">近 7 天新增</div><div class="v">' + s.total + '</div>' +
                '  <div class="sub">按提交时间统计</div></div>' +
                '<div class="kpi"><div class="k">待处理</div><div class="v">' + pending + '</div>' +
                '  <div class="sub">处理中 ' + inProgress + ' · 已完成 ' + completed + '</div></div>' +
                '<div class="kpi"><div class="k">待确认分类</div><div class="v">' + s.needs_review + '</div>' +
                '  <div class="sub">规则与模型都没把握，需人工判定</div></div>' +
                '<div class="kpi"><div class="k">平均首次认领</div><div class="v">' +
                (s.avg_first_response_minutes === null ? '—' : s.avg_first_response_minutes) +
                '<small>' + (s.avg_first_response_minutes === null ? '' : '分钟') + '</small></div>' +
                '  <div class="sub">平均完成 ' + (s.avg_resolve_hours === null ? '—' : s.avg_resolve_hours + ' 小时') + '</div></div>';
        } catch (e) {
            kpis.innerHTML = '<div class="empty" style="grid-column:1/-1">统计加载失败：' + esc(e.message) + '</div>';
        }
    }

    /* ---------------- 列表项 ---------------- */

    function ticketHtml(t, agentView) {
        var canClaim = agentView && (t.allowed_actions || []).indexOf('claim') >= 0;
        var confidence = t.category_confidence === null || t.category_confidence === undefined
            ? '' : '<span class="sep">|</span><span>置信度 ' + Math.round(t.category_confidence * 100) + '%</span>';
        return '<article class="ticket" data-open="' + t.id + '">' +
            '  <div class="ticket-top">' +
            '    <span class="pill ' + t.status + '">' + esc(t.status_label) + '</span>' +
            '    <span class="pill cat-' + t.category + '">' + esc(t.category_label) + '</span>' +
            (t.needs_review ? '<span class="pill review">待确认分类</span>' : '') +
            '    <span class="mono muted" style="font-size:11.5px">#' + t.id + '</span>' +
            '    <time>' + ago(t.created_at) + '</time>' +
            '  </div>' +
            '  <p class="ticket-content">' + esc(t.content) + '</p>' +
            '  <div class="ticket-meta">' +
            '    <span>提交 ' + esc(t.submitter.name) + ' · ' + esc(t.submitter.dept) + '</span>' +
            '    <span class="sep">|</span>' +
            '    <span>' + (t.assignee ? '处理人 ' + esc(t.assignee.name) : '未认领') + '</span>' +
            confidence +
            '  </div>' +
            (canClaim
                ? '<div class="row-actions"><button class="btn btn-soft btn-sm" data-claim="' + t.id + '">认领</button></div>'
                : '') +
            '</article>';
    }

    /* ---------------- 详情抽屉 ---------------- */

    async function openDetail(id) {
        try {
            var ticket = await api('/tickets/' + id);
            state.detail = ticket;
            renderDrawer(ticket);
            toggleDrawer(true);
        } catch (e) {
            toast(e.message, 'err');
        }
    }

    function toggleDrawer(open) {
        var drawer = document.getElementById('drawer');
        var mask = document.getElementById('mask');
        if (!drawer || !mask) return;
        drawer.classList.toggle('open', open);
        mask.classList.toggle('open', open);
    }

    function renderDrawer(t) {
        var drawer = document.getElementById('drawer');
        var percent = t.category_confidence === null || t.category_confidence === undefined
            ? null : Math.round(t.category_confidence * 100);
        var evidence = (t.category_evidence || []).map(function (item) {
            return '<span class="chip">' + esc(item) + '</span>';
        }).join('');
        var events = (t.events || []).map(eventHtml).join('');

        drawer.innerHTML =
            '<div class="drawer-head">' +
            '  <span class="pill ' + t.status + '">' + esc(t.status_label) + '</span>' +
            '  <h3>#' + t.id + '</h3>' +
            '  <span class="mono">' + esc(t.request_id) + '</span>' +
            '  <button class="drawer-close" data-close>×</button>' +
            '</div>' +
            '<div class="drawer-body">' +
            '  <div class="section">' +
            '    <div class="section-title">反馈原文</div>' +
            '    <div class="quote">' + esc(t.content) + '</div>' +
            '  </div>' +
            '  <div class="section">' +
            '    <div class="section-title">分类判定</div>' +
            '    <div class="cls-card">' +
            '      <div class="cls-top">' +
            '        <span class="pill cat-' + t.category + '">' + esc(t.category_label) + '</span>' +
            '        <span class="src">来源：' + sourceLabel(t.category_source) + '</span>' +
            (t.needs_review ? '<span class="pill review">待人工确认</span>' : '') +
            '      </div>' +
            (percent !== null
                ? '<div class="confidence"><div class="cap"><span>判定把握</span><span>' + percent + '%</span></div>' +
                  '<div class="bar"><i style="width:' + percent + '%"></i></div></div>'
                : '') +
            (evidence
                ? '<div class="evidence"><span class="label">命中原文</span>' + evidence + '</div>'
                : '<div class="evidence"><span class="label">未找到可靠依据，已转人工判定</span></div>') +
            '    </div>' +
            '    <div class="meta-grid">' +
            '      <div class="meta-item"><div class="k">提交人</div><div class="v">' + esc(t.submitter.name) + ' · ' + esc(t.submitter.dept) + '</div></div>' +
            '      <div class="meta-item"><div class="k">处理人</div><div class="v">' + (t.assignee ? esc(t.assignee.name) : '未认领') + '</div></div>' +
            '      <div class="meta-item"><div class="k">提交时间</div><div class="v">' + fmtFull(t.created_at) + '</div></div>' +
            '      <div class="meta-item"><div class="k">最后更新</div><div class="v">' + fmtFull(t.updated_at) + '</div></div>' +
            (t.closed_at ? '<div class="meta-item"><div class="k">完成时间</div><div class="v">' + fmtFull(t.closed_at) + '</div></div>' : '') +
            '      <div class="meta-item"><div class="k">版本</div><div class="v">v' + t.version + '</div></div>' +
            '    </div>' +
            '  </div>' +
            '  <div class="section">' +
            '    <div class="section-title">可执行操作</div>' +
            ownedNotice(t) +
            '    <div class="actions">' + actionButtons(t) + '</div>' +
            '  </div>' +
            '  <div class="section">' +
            '    <div class="section-title">变更记录</div>' +
            '    <div class="timeline">' + (events || '<span class="muted" style="font-size:12.5px">暂无记录</span>') + '</div>' +
            '  </div>' +
            '</div>';
    }

    /* 记录是否在别人名下：别人的单是只读的，先说明白，别让人点空 */
    function ownedByOther(t) {
        var me = state.me && state.me.user ? state.me.user.user_id : null;
        return !!(t.assignee && me && t.assignee.user_id !== me);
    }

    function ownedNotice(t) {
        if (!ownedByOther(t)) return '';
        var user = state.me && state.me.user;
        if (user && (user.role === 'agent' || user.role === 'admin')) {
            return '<div class="notice">该记录当前由 <b>' + esc(t.assignee.name) + '</b> 负责，你只能查看。' +
                '需要接手请等对方放回未认领后再认领。</div>';
        }
        return '<div class="notice">该记录当前由 <b>' + esc(t.assignee.name) + '</b> 负责处理，进展会记录在下方。</div>';
    }

    function actionButtons(t) {
        var actions = t.allowed_actions || [];
        var buttons = [];
        if (actions.indexOf('claim') >= 0) {
            buttons.push('<button class="btn btn-primary btn-sm" data-act="claim">认领</button>');
        }
        if (actions.indexOf('start') >= 0) {
            buttons.push('<button class="btn btn-primary btn-sm" data-act="start">开始处理</button>');
        }
        if (actions.indexOf('complete') >= 0) {
            buttons.push('<button class="btn btn-primary btn-sm" data-act="complete">标记完成</button>');
        }
        if (actions.indexOf('reopen') >= 0) {
            buttons.push('<button class="btn btn-sm" data-act="reopen">重新打开</button>');
        }
        if (actions.indexOf('release') >= 0) {
            buttons.push('<button class="btn btn-sm" data-act="release">放回未认领</button>');
        }
        if (actions.indexOf('correct_category') >= 0) {
            buttons.push('<button class="btn btn-sm" data-act="category">修正分类</button>');
        }
        if (actions.indexOf('add_note') >= 0) {
            buttons.push('<button class="btn btn-sm" data-act="note">加内部备注</button>');
        }
        if (actions.indexOf('cancel') >= 0) {
            buttons.push('<button class="btn btn-sm" data-act="cancel">撤销提交</button>');
        }
        if (!buttons.length) {
            return '<span class="muted" style="font-size:12.5px">当前身份没有可执行的操作</span>';
        }
        return buttons.join('');
    }

    function eventHtml(e) {
        var labels = {
            created: '提交',
            claimed: '认领',
            transferred: '转单',
            released: '放回未认领',
            cancelled: '撤销提交',
            status_changed: '状态变更',
            category_corrected: '分类修正',
            note_added: '内部备注'
        };
        var label = labels[e.event_type] || e.event_type;
        var internal = e.visibility === 'internal';
        var detail = '';
        if (e.event_type === 'status_changed') {
            detail = '<span class="muted">' + esc(statusLabel(e.from_value)) + ' → ' + esc(statusLabel(e.to_value)) + '</span>';
        } else if (e.event_type === 'category_corrected') {
            detail = '<span class="muted">' + esc(dictLabel('categories', e.from_value)) + ' → ' +
                esc(dictLabel('categories', e.to_value)) + '</span>';
        } else if (e.event_type === 'claimed') {
            detail = '<span class="muted">已认领，等待开始处理</span>';
        } else if (e.event_type === 'released') {
            detail = '<span class="muted">交回池子，待重新认领</span>';
        } else if (e.event_type === 'cancelled') {
            detail = '<span class="muted">提交人撤销</span>';
        } else if (e.event_type === 'transferred') {
            detail = '<span class="muted">历史转单记录</span>';
        }
        var operator = e.operator && e.operator.name ? '<span class="muted">' + esc(e.operator.name) + '</span>' : '';
        return '<div class="tl-item ' + (internal ? 'is-internal' : '') +
            (e.event_type === 'status_changed' && e.to_value === 'completed' ? ' is-done' : '') + '">' +
            '  <div class="tl-head"><strong>' + esc(label) + '</strong>' + operator + detail +
            '<time>' + fmt(e.created_at) + '</time></div>' +
            (e.note ? '<div class="tl-note ' + (internal ? 'internal' : '') + '">' + esc(e.note) + '</div>' : '') +
            '</div>';
    }

    /* ---------------- 处理动作 ---------------- */

    function handleAction(action) {
        var ticket = state.detail;
        if (!ticket) return;
        if (action === 'claim') {
            doClaim(ticket.id);
        } else if (action === 'start') {
            statusModal(ticket, 'in_progress', '开始处理');
        } else if (action === 'complete') {
            statusModal(ticket, 'completed', '标记完成');
        } else if (action === 'reopen') {
            statusModal(ticket, 'in_progress', '重新打开');
        } else if (action === 'release') {
            releaseModal(ticket);
        } else if (action === 'category') {
            categoryModal(ticket);
        } else if (action === 'note') {
            noteModal(ticket);
        } else if (action === 'cancel') {
            cancelModal(ticket);
        }
    }

    async function doClaim(id) {
        try {
            await api('/tickets/' + id + '/claim', {method: 'POST'});
            toast('已认领，点「开始处理」进入处理中');
            await refreshAfterAction(id);
        } catch (e) {
            toast(e.message, 'err');
        }
    }

    function statusModal(ticket, toStatus, title) {
        var needNote = toStatus === 'completed' || ticket.status === 'completed';
        openModal({
            title: title,
            desc: needNote ? '结论会写入变更记录，提交者可以看到' : '可选填说明',
            body: '<textarea id="modalNote" placeholder="' +
                (needNote ? '例如：已重启服务并扩容，问题已恢复' : '可补充说明（可留空）') + '"></textarea>',
            confirmText: '确认',
            onConfirm: async function () {
                var noteValue = document.getElementById('modalNote').value.trim();
                if (needNote && (noteValue.length < 5 || noteValue.length > 500)) {
                    throw new Error('该操作需要 5-500 字的说明');
                }
                await api('/tickets/' + ticket.id + '/status', {
                    method: 'PATCH',
                    body: {to_status: toStatus, note: noteValue, expected_version: ticket.version}
                });
                closeModal();
                toast('状态已更新');
                await refreshAfterAction(ticket.id);
            }
        });
    }

    function releaseModal(ticket) {
        openModal({
            title: '放回未认领',
            desc: '放回后会回到「待处理 · 未认领」，其他人可以重新认领',
            body: '<textarea id="modalReleaseNote" placeholder="可填写放回原因（5-200 字，可留空），例如：缺少运维权限，需转交"></textarea>',
            confirmText: '确认放回',
            onConfirm: async function () {
                var noteValue = document.getElementById('modalReleaseNote').value.trim();
                if (noteValue && (noteValue.length < 5 || noteValue.length > 200)) {
                    throw new Error('放回原因要么不填，要么写 5-200 字');
                }
                await api('/tickets/' + ticket.id + '/release', {
                    method: 'POST',
                    body: {note: noteValue, expected_version: ticket.version}
                });
                closeModal();
                toast('已放回未认领');
                await refreshAfterAction(ticket.id);
            }
        });
    }

    function cancelModal(ticket) {
        openModal({
            title: '撤销提交',
            desc: '',
            body: '<div class="notice" style="margin:0">撤销后这条反馈不再进入处理队列，状态变为「已取消」。' +
                '一旦有人认领就无法撤销。确定撤销吗？</div>',
            confirmText: '确认撤销',
            onConfirm: async function () {
                await api('/tickets/' + ticket.id + '/cancel', {method: 'POST'});
                closeModal();
                toast('已撤销提交');
                await refreshAfterAction(ticket.id);
            }
        });
    }

    function categoryModal(ticket) {
        openModal({
            title: '修正分类',
            desc: '修正会记入变更记录，并把判定来源标记为人工',
            body: '<label class="field-label">目标分类</label>' +
                '<select id="modalCategory">' + categoryOptions() + '</select>' +
                '<label class="field-label" style="margin-top:12px">修正原因<span class="hint">5-200 字</span></label>' +
                '<textarea id="modalReason" placeholder="例如：原文描述的是账号被锁定，属于系统故障而非权限申请"></textarea>',
            confirmText: '保存',
            onConfirm: async function () {
                var category = document.getElementById('modalCategory').value;
                var reason = document.getElementById('modalReason').value.trim();
                if (reason.length < 5) {
                    throw new Error('修正原因至少 5 个字');
                }
                await api('/tickets/' + ticket.id + '/category', {
                    method: 'PATCH',
                    body: {category: category, reason: reason}
                });
                closeModal();
                toast('分类已修正');
                await refreshAfterAction(ticket.id);
            }
        });
    }

    function noteModal(ticket) {
        openModal({
            title: '追加内部备注',
            desc: '备注仅技术支持可见，提交者看不到',
            body: '<textarea id="modalNoteContent" placeholder="例如：已核对账号策略，等待本人来电确认"></textarea>',
            confirmText: '保存',
            onConfirm: async function () {
                var content = document.getElementById('modalNoteContent').value.trim();
                if (!content) {
                    throw new Error('备注内容不能为空');
                }
                await api('/tickets/' + ticket.id + '/notes', {
                    method: 'POST',
                    body: {content: content}
                });
                closeModal();
                toast('备注已记录');
                await refreshAfterAction(ticket.id);
            }
        });
    }

    async function refreshAfterAction(id) {
        await openDetail(id);
        var user = state.me && state.me.user;
        if (user && (user.role === 'agent' || user.role === 'admin')) {
            await loadAgentList(state.page);
            loadStats();
        } else {
            await loadMyList();
        }
    }

    /* ---------------- 弹窗 ---------------- */

    function openModal(config) {
        modalRoot.innerHTML =
            '<div class="modal-mask" data-modal-mask>' +
            '  <div class="modal">' +
            '    <h3>' + esc(config.title) + '</h3>' +
            (config.desc ? '<div class="desc">' + esc(config.desc) + '</div>' : '') +
            '    <div class="body">' + config.body + '</div>' +
            '    <div class="err hidden" id="modalErr"></div>' +
            '    <div class="foot">' +
            '      <button class="btn" data-cancel>取消</button>' +
            '      <button class="btn btn-primary" data-ok>' + esc(config.confirmText || '确认') + '</button>' +
            '    </div>' +
            '  </div>' +
            '</div>';

        var mask = modalRoot.querySelector('[data-modal-mask]');
        var okBtn = modalRoot.querySelector('[data-ok]');
        var errBox = document.getElementById('modalErr');

        mask.addEventListener('click', function (event) {
            if (event.target === mask) closeModal();
        });
        modalRoot.querySelector('[data-cancel]').onclick = closeModal;
        okBtn.onclick = async function () {
            okBtn.disabled = true;
            errBox.classList.add('hidden');
            try {
                await config.onConfirm();
            } catch (e) {
                errBox.textContent = e.message;
                errBox.classList.remove('hidden');
                okBtn.disabled = false;
            }
        };

        var firstField = modalRoot.querySelector('textarea, select');
        if (firstField) firstField.focus();
    }

    function closeModal() {
        modalRoot.innerHTML = '';
    }

    /* ---------------- 启动 ---------------- */

    boot();
})();
