/*
 * PromptGuard dashboard: plain JavaScript, no framework.
 *
 * How it works:
 *  1. Login form → POST /api/v1/auth/login → session token "pgs_..."
 *  2. The token is kept in sessionStorage (cleared when the tab closes) and sent as
 *     "Authorization: Bearer pgs_..." on every API call. No cookies, so no CSRF risk.
 *  3. Tabs are shown according to the user's role. The API enforces the same rules anyway:
 *     hiding a tab is for convenience, NOT security.
 *
 * XSS safety: server data is NEVER inserted with innerHTML. The el() helper puts every value
 * in as a text node, so "<script>" in a prompt is displayed as text, not executed.
 */
'use strict';

const STORAGE_KEY = 'pg_session';
const ALL = ['EMPLOYEE', 'TEAM_ADMIN', 'COMPLIANCE_OFFICER', 'ADMIN'];
const OVERSIGHT = ['COMPLIANCE_OFFICER', 'ADMIN'];

const TABS = [
    { id: 'overview', label: 'Overview', roles: ALL, render: renderOverview },
    { id: 'playground', label: 'Try a prompt', roles: ALL, render: renderPlayground },
    { id: 'audit', label: 'Audit log', roles: OVERSIGHT, render: renderAudit },
    { id: 'usage', label: 'Usage', roles: ['TEAM_ADMIN', ...OVERSIGHT], render: renderUsage },
    { id: 'policies', label: 'Policies', roles: OVERSIGHT, render: renderPolicies },
    { id: 'keywords', label: 'Keywords', roles: OVERSIGHT, render: renderKeywords },
    { id: 'users', label: 'Users', roles: ['ADMIN'], render: renderUsers },
    { id: 'account', label: 'Account', roles: ALL, render: renderAccount },
];

let session = null;     // { token, expiresAt, user }
let currentTab = 'overview';

// ======================================================================== helpers

/** Create an element. Strings/numbers become TEXT nodes (safe), never HTML. */
function el(tag, attrs = {}, ...children) {
    const node = document.createElement(tag);
    for (const [key, value] of Object.entries(attrs)) {
        if (value === null || value === undefined || value === false) continue;
        if (key === 'class') node.className = value;
        else if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
        else if (key === 'value') node.value = value;
        else node.setAttribute(key, value === true ? '' : value);
    }
    for (const child of children.flat()) {
        if (child === null || child === undefined || child === false) continue;
        node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
}

const $ = (id) => document.getElementById(id);

/** Call the PromptGuard API. Throws an Error with the server's message on failure. */
async function api(method, path, body) {
    const headers = { 'Content-Type': 'application/json' };
    if (session) headers.Authorization = 'Bearer ' + session.token;
    const response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });

    if (response.status === 401 && session && path !== '/api/v1/auth/login') {
        signOut('Your session has expired. Please sign in again.');
        throw new Error('Session expired');
    }
    const text = await response.text();
    const data = text ? JSON.parse(text) : null;
    if (!response.ok) {
        const message = (data && (data.message || (data.error && data.error.message))) || ('HTTP ' + response.status);
        const details = data && data.fieldErrors ? Object.values(data.fieldErrors).join(', ') : '';
        throw new Error(details ? message + ': ' + details : message);
    }
    return data;
}

function toast(message, isError = false) {
    const box = $('toast');
    box.textContent = message;
    box.className = 'toast' + (isError ? ' error' : '');
    box.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => { box.hidden = true; }, 4000);
}

function badge(value, extraClass) {
    return el('span', { class: 'badge badge-' + (extraClass || value) }, value);
}

function money(value) {
    if (value === null || value === undefined) return 'n/a';
    const n = Number(value);
    // Tiny AI costs ($0.00135) need more decimals than invoices do.
    const digits = n !== 0 && Math.abs(n) < 1 ? 4 : 2;
    return '$' + n.toFixed(digits);
}

function number(value) {
    return Number(value || 0).toLocaleString();
}

function when(iso) {
    return iso ? new Date(iso).toLocaleString() : '';
}

function isoDate(date) {
    return date.toISOString().slice(0, 10);
}

function firstOfMonth() {
    const now = new Date();
    return isoDate(new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), 1)));
}

function pageHead(title, subtitle, ...actions) {
    return el('div', { class: 'page-head' },
        el('div', {}, el('h1', {}, title), subtitle ? el('p', { class: 'muted' }, subtitle) : null),
        el('div', {}, ...actions));
}

function field(label, input) {
    return el('div', { class: 'field' }, el('label', {}, label), input);
}

function select(options, value) {
    return el('select', {}, ...options.map(([v, text]) => el('option', { value: v, selected: v === value }, text)));
}

function emptyRow(columns, message) {
    return el('tr', {}, el('td', { class: 'empty', colspan: columns }, message));
}

/** A budget bar. Width is set from JavaScript, which the Content-Security-Policy allows. */
function budgetBar(percent) {
    const fill = el('div', { class: 'bar-fill' + (percent >= 100 ? ' danger' : percent >= 80 ? ' warn' : '') });
    requestAnimationFrame(() => { fill.style.width = Math.min(100, percent) + '%'; });
    return el('div', { class: 'bar' }, fill);
}

function hasRole(...roles) {
    return session && roles.includes(session.user.role);
}

// ======================================================================== session

function saveSession(data) {
    session = { token: data.token, expiresAt: data.expiresAt, user: data.user };
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
}

function loadSession() {
    try {
        const stored = JSON.parse(sessionStorage.getItem(STORAGE_KEY));
        if (stored && new Date(stored.expiresAt) > new Date()) return stored;
    } catch (ignored) { /* corrupted storage → treat as logged out */ }
    sessionStorage.removeItem(STORAGE_KEY);
    return null;
}

function signOut(message) {
    if (session) {
        // Tell the server to delete the session (fire and forget).
        fetch('/api/v1/auth/logout', { method: 'POST', headers: { Authorization: 'Bearer ' + session.token } }).catch(() => {});
    }
    session = null;
    sessionStorage.removeItem(STORAGE_KEY);
    showLogin(message);
}

function showLogin(message) {
    $('app-view').hidden = true;
    $('login-view').hidden = false;
    const error = $('login-error');
    error.hidden = !message;
    error.textContent = message || '';
    $('login-password').value = '';
    $('login-email').focus();
}

function showApp() {
    $('login-view').hidden = true;
    $('app-view').hidden = false;
    $('user-name').textContent = session.user.fullName;
    $('user-role').textContent = session.user.role.replace('_', ' ');

    const tabs = $('tabs');
    tabs.replaceChildren(...TABS.filter((t) => t.roles.includes(session.user.role)).map((t) =>
        el('button', { class: 'tab', type: 'button', 'data-tab': t.id, onclick: () => openTab(t.id) }, t.label)));
    const wanted = location.hash.slice(1);
    openTab(TABS.some((t) => t.id === wanted && t.roles.includes(session.user.role)) ? wanted : 'overview');
}

async function openTab(id) {
    const tab = TABS.find((t) => t.id === id);
    currentTab = id;
    history.replaceState(null, '', '#' + id);
    document.querySelectorAll('.tab').forEach((b) => b.classList.toggle('active', b.dataset.tab === id));
    const content = $('content');
    content.replaceChildren(el('p', { class: 'muted' }, 'Loading...'));
    try {
        const view = await tab.render();
        if (currentTab === id) content.replaceChildren(view);   // ignore if the user switched tabs meanwhile
    } catch (error) {
        if (currentTab === id) content.replaceChildren(el('div', { class: 'card form-error' }, error.message));
    }
}

// ======================================================================== Overview

async function renderOverview() {
    const user = session.user;
    const root = el('div', {}, pageHead('Overview', 'Welcome, ' + user.fullName));

    const stats = el('div', { class: 'grid' },
        el('div', { class: 'card' },
            el('div', { class: 'stat-label' }, 'Signed in as'),
            el('div', { class: 'stat-value' }, user.role.replace('_', ' ')),
            el('div', { class: 'muted' }, user.email + (user.teamName ? ' · ' + user.teamName : ''))));
    root.append(stats);

    if (hasRole(...OVERSIGHT)) {
        const usage = await api('GET', '/api/v1/usage?groupBy=TEAM');
        stats.append(
            statCard('Requests this month', number(usage.totals.requests), number(usage.totals.blockedRequests) + ' blocked'),
            statCard('AI spend this month', money(usage.totals.costUsd),
                number(usage.totals.promptTokens + usage.totals.completionTokens) + ' tokens'));

        const teams = await api('GET', '/api/v1/teams');
        const budgets = await Promise.all(teams.map((t) => api('GET', '/api/v1/teams/' + t.id + '/budget')));
        root.append(budgetCard('Team budgets (this month)', budgets));
    } else if (hasRole('TEAM_ADMIN') && user.teamId) {
        const budget = await api('GET', '/api/v1/teams/' + user.teamId + '/budget');
        root.append(budgetCard('Your team budget (this month)', [budget]));
    } else {
        root.append(el('div', { class: 'card' },
            el('h2', {}, 'Using PromptGuard'),
            el('p', {}, 'Point your AI tools at PromptGuard instead of OpenAI and use your personal API key:'),
            el('pre', {}, 'Base URL:  ' + location.origin + '/v1\nAPI key:   pg_... (from your admin)'),
            el('p', { class: 'muted' }, 'Sensitive data is masked before it reaches the AI. Try it in "Try a prompt".')));
    }

    if (hasRole('ADMIN')) {
        const providers = await api('GET', '/api/v1/providers');
        root.append(el('div', { class: 'card' }, el('h2', {}, 'AI providers'),
            el('div', { class: 'table-wrap' }, el('table', {},
                el('thead', {}, el('tr', {}, el('th', {}, 'Provider'), el('th', {}, 'Circuit'),
                    el('th', { class: 'num' }, 'Recent calls'), el('th', { class: 'num' }, 'Failures'))),
                el('tbody', {}, providers.map((p) => el('tr', {},
                    el('td', {}, p.name), el('td', {}, badge(p.circuitState)),
                    el('td', { class: 'num' }, p.recentCalls), el('td', { class: 'num' }, p.recentFailures))))))));
    }
    return root;
}

function statCard(label, value, sub) {
    return el('div', { class: 'card' }, el('div', { class: 'stat-label' }, label),
        el('div', { class: 'stat-value' }, value), el('div', { class: 'muted' }, sub));
}

function budgetCard(title, budgets) {
    return el('div', { class: 'card' }, el('h2', {}, title),
        budgets.length === 0 ? el('p', { class: 'muted' }, 'No teams yet.') : null,
        budgets.map((b) => {
            const percent = b.unlimited ? 0 : Number(b.percentUsed);
            return el('div', { class: 'budget-row' },
                el('div', { class: 'budget-head' },
                    el('strong', {}, b.teamName),
                    el('span', { class: 'muted' }, b.unlimited
                        ? money(b.spentThisMonthUsd) + ' spent · no limit'
                        : money(b.spentThisMonthUsd) + ' of ' + money(b.monthlyBudgetUsd) + ' (' + percent.toFixed(1) + '%)')),
                b.unlimited ? null : budgetBar(percent));
        }));
}

// ======================================================================== Playground

function renderPlayground() {
    const input = el('textarea', { placeholder: 'Type a prompt...' },
        'Customer Priya (priya.fernando@acme.com, +94 77 123 4567) was charged twice on 4111 1111 1111 1111.');
    const result = el('div');
    const button = el('button', { class: 'btn btn-primary', type: 'button' }, 'Scan');

    button.addEventListener('click', async () => {
        button.disabled = true;
        try {
            const scan = await api('POST', '/api/v1/scan', { text: input.value });
            result.replaceChildren(scanResult(scan));
        } catch (error) {
            toast(error.message, true);
        } finally {
            button.disabled = false;
        }
    });

    return el('div', {},
        pageHead('Try a prompt', 'See exactly what PromptGuard would do. Nothing is sent to any AI.'),
        el('div', { class: 'card' }, input, el('div', { class: 'pager' }, button)),
        result);
}

function scanResult(scan) {
    return el('div', { class: 'card' },
        el('div', { class: 'page-head' },
            el('h2', {}, 'Result'),
            el('div', {}, 'Decision: ', badge(scan.decision),
                scan.blockedBy.length ? el('span', { class: 'muted' }, '  blocked by ' + scan.blockedBy.join(', ')) : null)),
        el('div', { class: 'stat-label' }, 'What the AI would receive'),
        el('div', { class: 'masked-output' }, highlightTokens(scan.maskedText)),
        scan.decision === 'BLOCK'
            ? el('p', { class: 'form-error' }, 'This prompt would be BLOCKED: the AI would never see it.') : null,
        el('div', { class: 'table-wrap' }, el('table', {},
            el('thead', {}, el('tr', {}, el('th', {}, 'Type'), el('th', {}, 'Action'), el('th', {}, 'Token'), el('th', {}, 'Position'))),
            el('tbody', {}, scan.detections.length === 0 ? emptyRow(4, 'Nothing sensitive found.') :
                scan.detections.map((d) => el('tr', {}, el('td', {}, d.type), el('td', {}, badge(d.action)),
                    el('td', {}, el('code', {}, d.token || '(left as-is)')), el('td', {}, d.start + '-' + d.end)))))));
}

/** Wrap <EMAIL_1>-style tokens in highlighted spans, built as text nodes (safe). */
function highlightTokens(text) {
    const parts = text.split(/(<[A-Z_]+_\d+>)/g);
    return parts.map((part) => /^<[A-Z_]+_\d+>$/.test(part) ? el('span', { class: 'token' }, part) : part);
}

// ======================================================================== Audit log

async function renderAudit() {
    const outcome = select([['', 'Any outcome'], ['COMPLETED', 'Completed'], ['BLOCKED', 'Blocked'], ['FAILED', 'Failed']], '');
    const decision = select([['', 'Any decision'], ['ALLOW', 'Allow'], ['MASK', 'Mask'], ['BLOCK', 'Block']], '');
    const userId = el('input', { type: 'number', min: '1', placeholder: 'User id' });
    const from = el('input', { type: 'date' });
    const to = el('input', { type: 'date' });
    const tbody = el('tbody');
    const pageInfo = el('span', { class: 'muted' });
    const prev = el('button', { class: 'btn btn-sm', type: 'button' }, 'Previous');
    const next = el('button', { class: 'btn btn-sm', type: 'button' }, 'Next');
    let page = 0;

    async function load() {
        const params = new URLSearchParams({ page, size: 20 });
        if (outcome.value) params.set('outcome', outcome.value);
        if (decision.value) params.set('decision', decision.value);
        if (userId.value) params.set('userId', userId.value);
        if (from.value) params.set('from', from.value);
        if (to.value) params.set('to', to.value);
        try {
            const data = await api('GET', '/api/v1/audit-logs?' + params);
            tbody.replaceChildren(...(data.content.length === 0 ? [emptyRow(8, 'No audit entries match.')] : data.content.map(auditRow)));
            pageInfo.textContent = 'Page ' + (data.page + 1) + ' of ' + Math.max(1, data.totalPages) + ' · ' + number(data.totalElements) + ' entries';
            prev.disabled = data.page === 0;
            next.disabled = data.page + 1 >= data.totalPages;
        } catch (error) {
            toast(error.message, true);
        }
    }

    const search = () => { page = 0; load(); };
    prev.addEventListener('click', () => { page--; load(); });
    next.addEventListener('click', () => { page++; load(); });
    await load();

    return el('div', {},
        pageHead('Audit log', 'Every gateway request. Prompts are stored MASKED: never the real values.'),
        el('div', { class: 'card' },
            el('div', { class: 'filters' }, field('Outcome', outcome), field('Decision', decision), field('User', userId),
                field('From', from), field('To', to), el('button', { class: 'btn btn-primary', type: 'button', onclick: search }, 'Search')),
            el('div', { class: 'table-wrap' }, el('table', {},
                el('thead', {}, el('tr', {}, el('th', {}, 'Time'), el('th', {}, 'User'), el('th', {}, 'Outcome'),
                    el('th', {}, 'Decision'), el('th', {}, 'Provider'), el('th', { class: 'num' }, 'Tokens'),
                    el('th', { class: 'num' }, 'Cost'), el('th', {}, 'Masked prompt'))),
                tbody)),
            el('div', { class: 'pager' }, pageInfo, prev, next)));
}

function auditRow(a) {
    const prompt = el('div', { class: 'prompt-cell collapsed', title: 'Click to expand' }, a.maskedPrompt || '');
    prompt.addEventListener('click', () => prompt.classList.toggle('collapsed'));
    const extras = [];
    if (a.cacheHit) extras.push('cache hit');
    if (a.responseRedactions) extras.push(a.responseRedactions + ' redacted in answer');
    if (a.errorMessage) extras.push(a.errorMessage);
    return el('tr', {},
        el('td', { class: 'small' }, when(a.createdAt)),
        el('td', {}, a.userEmail || '', el('div', { class: 'muted small' }, a.teamName || '')),
        el('td', {}, badge(a.outcome)),
        el('td', {}, badge(a.decision), el('div', { class: 'muted small' }, a.detectionCount + ' found')),
        el('td', {}, a.provider || '-', el('div', { class: 'muted small' }, extras.join(' · '))),
        el('td', { class: 'num' }, number((a.promptTokens || 0) + (a.completionTokens || 0))),
        el('td', { class: 'num' }, money(a.costUsd)),
        el('td', {}, prompt, highlightNote(a)));
}

function highlightNote(a) {
    return a.outcome === 'BLOCKED' ? el('div', { class: 'muted small' }, 'Never sent to the AI') : null;
}

// ======================================================================== Usage

async function renderUsage() {
    const groupBy = select([['TEAM', 'Team'], ['USER', 'User'], ['MODEL', 'Model']], 'TEAM');
    const from = el('input', { type: 'date', value: firstOfMonth() });
    const to = el('input', { type: 'date', value: isoDate(new Date()) });
    const body = el('tbody');
    const head = el('tr');

    async function load() {
        try {
            const params = new URLSearchParams({ groupBy: groupBy.value, from: from.value, to: to.value });
            const report = await api('GET', '/api/v1/usage?' + params);
            const maxCost = Math.max(...report.rows.map((r) => Number(r.costUsd)), 0);
            head.replaceChildren(el('th', {}, groupBy.options[groupBy.selectedIndex].text),
                el('th', { class: 'num' }, 'Requests'), el('th', { class: 'num' }, 'Blocked'),
                el('th', { class: 'num' }, 'Tokens'), el('th', { class: 'num' }, 'Cost'), el('th', {}, 'Share of cost'));
            const rows = report.rows.map((r) => usageRow(r, maxCost));
            body.replaceChildren(...(rows.length ? rows : [emptyRow(6, 'No usage in this period.')]),
                rows.length ? usageRow(report.totals, 0, true) : '');
        } catch (error) {
            toast(error.message, true);
        }
    }
    await load();

    return el('div', {},
        pageHead('Usage', hasRole('TEAM_ADMIN') ? 'Your team only.' : 'Requests, tokens and AI spend.'),
        el('div', { class: 'card' },
            el('div', { class: 'filters' }, field('Group by', groupBy), field('From', from), field('To', to),
                el('button', { class: 'btn btn-primary', type: 'button', onclick: load }, 'Show')),
            el('div', { class: 'table-wrap' }, el('table', {}, el('thead', {}, head), body))));
}

function usageRow(r, maxCost, isTotal = false) {
    const share = maxCost > 0 ? (Number(r.costUsd) / maxCost) * 100 : 0;
    return el('tr', { class: isTotal ? 'total' : null },
        el('td', {}, r.key),
        el('td', { class: 'num' }, number(r.requests)),
        el('td', { class: 'num' }, number(r.blockedRequests)),
        el('td', { class: 'num' }, number(r.promptTokens + r.completionTokens)),
        el('td', { class: 'num' }, money(r.costUsd)),
        el('td', {}, isTotal ? '' : budgetBar(share)));
}

// ======================================================================== Policies

async function renderPolicies() {
    const rules = await api('GET', '/api/v1/policies');
    return el('div', {},
        pageHead('Policies', 'What happens to each kind of sensitive data. Changes apply to the next request.'),
        el('div', { class: 'card' }, el('div', { class: 'table-wrap' }, el('table', {},
            el('thead', {}, el('tr', {}, el('th', {}, 'Data type'), el('th', {}, 'Action'), el('th', {}, 'Enabled'),
                el('th', {}, 'Last changed'), el('th', {}, ''))),
            el('tbody', {}, rules.map(policyRow))))));
}

function policyRow(rule) {
    const action = select([['ALLOW', 'ALLOW: send as-is'], ['MASK', 'MASK: replace with token'], ['BLOCK', 'BLOCK: refuse prompt']], rule.action);
    const enabled = el('input', { type: 'checkbox' });
    enabled.checked = rule.enabled;
    const changed = el('td', { class: 'small muted' }, when(rule.updatedAt));
    const save = el('button', { class: 'btn btn-sm', type: 'button' }, 'Save');
    save.addEventListener('click', async () => {
        save.disabled = true;
        try {
            const updated = await api('PUT', '/api/v1/policies/' + rule.detectorType, { action: action.value, enabled: enabled.checked });
            changed.textContent = when(updated.updatedAt);
            toast(rule.detectorType + ' → ' + updated.action + (updated.enabled ? '' : ' (disabled)'));
        } catch (error) {
            toast(error.message, true);
        } finally {
            save.disabled = false;
        }
    });
    return el('tr', {}, el('td', {}, el('strong', {}, rule.detectorType)), el('td', {}, action),
        el('td', {}, enabled), changed, el('td', {}, save));
}

// ======================================================================== Keywords

async function renderKeywords() {
    const list = el('tbody');
    const input = el('input', { placeholder: 'e.g. Project Falcon', maxlength: '100' });

    async function load() {
        const keywords = await api('GET', '/api/v1/keywords');
        list.replaceChildren(...(keywords.length === 0 ? [emptyRow(3, 'No custom keywords yet.')] : keywords.map((k) => {
            const remove = el('button', { class: 'btn btn-sm btn-danger', type: 'button' }, 'Delete');
            remove.addEventListener('click', async () => {
                if (!confirm('Delete keyword "' + k.keyword + '"?')) return;
                try { await api('DELETE', '/api/v1/keywords/' + k.id); toast('Keyword deleted'); load(); } catch (e) { toast(e.message, true); }
            });
            return el('tr', {}, el('td', {}, el('strong', {}, k.keyword)), el('td', { class: 'small muted' }, when(k.createdAt)), el('td', {}, remove));
        })));
    }

    const form = el('form', { class: 'filters' }, field('New keyword', input),
        el('button', { class: 'btn btn-primary', type: 'submit' }, 'Add'));
    form.addEventListener('submit', async (event) => {
        event.preventDefault();   // stop the browser from reloading the page
        try {
            await api('POST', '/api/v1/keywords', { keyword: input.value });
            input.value = '';
            toast('Keyword added: it protects the very next prompt');
            load();
        } catch (error) {
            toast(error.message, true);
        }
    });
    await load();

    return el('div', {},
        pageHead('Custom keywords', 'Company-specific words (project codenames, client names) handled by the CUSTOM_KEYWORD policy.'),
        el('div', { class: 'card' }, form,
            el('div', { class: 'table-wrap' }, el('table', {},
                el('thead', {}, el('tr', {}, el('th', {}, 'Keyword'), el('th', {}, 'Added'), el('th', {}, ''))), list))));
}

// ======================================================================== Users

async function renderUsers() {
    const [users, teams] = await Promise.all([api('GET', '/api/v1/users'), api('GET', '/api/v1/teams')]);
    const secretArea = el('div');

    const email = el('input', { type: 'email', required: true, placeholder: 'name@company.com' });
    const name = el('input', { required: true, placeholder: 'Full name' });
    const role = select(ALL.map((r) => [r, r.replace('_', ' ')]), 'EMPLOYEE');
    const team = select([['', 'No team'], ...teams.map((t) => [String(t.id), t.name])], teams.length ? String(teams[0].id) : '');

    const form = el('form', { class: 'form-row' }, field('Email', email), field('Name', name), field('Role', role), field('Team', team),
        el('button', { class: 'btn btn-primary', type: 'submit' }, 'Create user'));
    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        try {
            const created = await api('POST', '/api/v1/users', {
                email: email.value, fullName: name.value, role: role.value, teamId: team.value ? Number(team.value) : null });
            secretArea.replaceChildren(secretBox('API key for ' + created.user.email, created.apiKey));
            form.reset();
            toast('User created');
            refreshTable();
        } catch (error) {
            toast(error.message, true);
        }
    });

    const tbody = el('tbody');
    function fillTable(list) {
        tbody.replaceChildren(...list.map((u) => {
            const actions = el('td', {});
            if (u.id !== session.user.id) {
                const rotate = el('button', { class: 'btn btn-sm', type: 'button' }, 'New key');
                rotate.addEventListener('click', async () => {
                    if (!confirm('Issue a new API key for ' + u.email + '? The old key stops working immediately.')) return;
                    try { const r = await api('POST', '/api/v1/users/' + u.id + '/api-key'); secretArea.replaceChildren(secretBox('New API key for ' + u.email, r.apiKey)); } catch (e) { toast(e.message, true); }
                });
                actions.append(rotate, ' ');
                if (u.active) {
                    const deactivate = el('button', { class: 'btn btn-sm btn-danger', type: 'button' }, 'Deactivate');
                    deactivate.addEventListener('click', async () => {
                        if (!confirm('Deactivate ' + u.email + '? They lose access immediately.')) return;
                        try { await api('POST', '/api/v1/users/' + u.id + '/deactivate'); toast('User deactivated'); refreshTable(); } catch (e) { toast(e.message, true); }
                    });
                    actions.append(deactivate);
                }
            }
            return el('tr', {}, el('td', {}, u.id), el('td', {}, el('strong', {}, u.fullName), el('div', { class: 'muted small' }, u.email)),
                el('td', {}, u.role.replace('_', ' ')), el('td', {}, u.teamName || '-'),
                el('td', {}, badge(u.active ? 'active' : 'inactive')), actions);
        }));
    }
    async function refreshTable() {
        fillTable(await api('GET', '/api/v1/users'));
    }
    fillTable(users);

    return el('div', {},
        pageHead('Users', 'Create users and manage their API keys.'),
        el('div', { class: 'card' }, el('h2', {}, 'New user'), form, secretArea),
        el('div', { class: 'card' }, el('div', { class: 'table-wrap' }, el('table', {},
            el('thead', {}, el('tr', {}, el('th', {}, 'ID'), el('th', {}, 'User'), el('th', {}, 'Role'), el('th', {}, 'Team'),
                el('th', {}, 'Status'), el('th', {}, ''))), tbody))));
}

/** Show a secret ONCE with a copy button. It's never stored in the page or the browser. */
function secretBox(title, secret) {
    const copy = el('button', { class: 'btn btn-sm', type: 'button' }, 'Copy');
    copy.addEventListener('click', async () => {
        try { await navigator.clipboard.writeText(secret); toast('Copied'); } catch (e) { toast('Copy failed: select the key manually', true); }
    });
    return el('div', { class: 'secret-box' },
        el('strong', {}, title),
        el('div', { class: 'small' }, 'Shown only once. Store it now: PromptGuard keeps only a hash.'),
        el('div', { class: 'secret-value' }, el('code', {}, secret), copy));
}

// ======================================================================== Account

function renderAccount() {
    const current = el('input', { type: 'password', autocomplete: 'current-password' });
    const next = el('input', { type: 'password', autocomplete: 'new-password', minlength: '10', maxlength: '72', required: true });
    const confirmInput = el('input', { type: 'password', autocomplete: 'new-password', required: true });
    const form = el('form', { class: 'form-row' }, field('Current password', current), field('New password (10-72)', next),
        field('Repeat new password', confirmInput), el('button', { class: 'btn btn-primary', type: 'submit' }, 'Change password'));

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (next.value !== confirmInput.value) { toast('The new passwords do not match', true); return; }
        try {
            await api('PUT', '/api/v1/me/password', { currentPassword: current.value, newPassword: next.value });
            form.reset();
            toast('Password changed');
        } catch (error) {
            toast(error.message, true);
        }
    });

    const user = session.user;
    return el('div', {},
        pageHead('Account', ''),
        el('div', { class: 'card' }, el('h2', {}, 'Profile'),
            el('p', {}, el('strong', {}, user.fullName), ' · ', user.email),
            el('p', { class: 'muted' }, 'Role: ' + user.role + (user.teamName ? ' · Team: ' + user.teamName : '')),
            el('p', { class: 'muted small' }, 'This session expires ' + when(session.expiresAt) + '.')),
        el('div', { class: 'card' }, el('h2', {}, 'Change password'), form));
}

// ======================================================================== start

document.addEventListener('DOMContentLoaded', async () => {
    $('login-form').addEventListener('submit', async (event) => {
        event.preventDefault();
        const button = $('login-submit');
        button.disabled = true;
        $('login-error').hidden = true;
        try {
            const data = await api('POST', '/api/v1/auth/login', { email: $('login-email').value, password: $('login-password').value });
            saveSession(data);
            showApp();
        } catch (error) {
            showLogin(error.message);
        } finally {
            button.disabled = false;
        }
    });
    $('logout-btn').addEventListener('click', () => signOut());

    // Back/forward buttons and typed URLs like #audit change only the "#..." part: no page reload,
    // just a 'hashchange' event. Open the matching tab if this user may see it.
    window.addEventListener('hashchange', () => {
        const wanted = location.hash.slice(1);
        const tab = TABS.find((t) => t.id === wanted);
        if (session && tab && tab.roles.includes(session.user.role) && wanted !== currentTab) openTab(wanted);
    });

    session = loadSession();
    if (!session) { showLogin(); return; }
    try {
        session.user = await api('GET', '/api/v1/me');   // token still valid on the server?
        showApp();
    } catch (ignored) {
        showLogin();
    }
});
