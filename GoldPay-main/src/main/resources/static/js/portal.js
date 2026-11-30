/*
 * GoldPay operations portal.
 *
 * One page, hash-routed views. Every backend call goes through api(), which
 * returns the parsed body instead of throwing, so a failure can be shown the
 * same way as a success.
 */
(function () {
    'use strict';

    const $ = (selector, root) => (root || document).querySelector(selector);
    const $$ = (selector, root) => Array.prototype.slice.call((root || document).querySelectorAll(selector));

    const LS_USER = 'gp.portal.user';
    const LS_CUSTOMER = 'gp.portal.customer';

    const state = {
        view: 'overview',
        users: [],
        overview: null,
        settings: null,
        traffic: [],
        trafficExpanded: new Set(),
        trafficTimer: null,
        logs: '',
        logTimer: null,
        logExpanded: true,
        codeRotationTimer: null,
        codeStatusTimer: null,
        codeExpiryTimer: null,
        codes: null,
        lastPayment: null,
        scanner: null,
        scanning: false,
        pushPoll: null
    };

    const VIEW_META = {
        overview: ['Overview', 'What the demo backend currently holds.'],
        transactions: ['Transactions', 'Payment and refund rows stored by the demo.'],
        inspector: ['API inspector', 'Every request and response the backend handled recently, in both directions.'],
        logs: ['Logs', 'Weekly backend logs: current week plus previous weeks, with level and text filters.'],
        scan: ['Scan & pay', 'Merchant code identification, confirmation and wallet debit.'],
        codes: ['Payer codes', 'Generate codes the payer shows to a merchant.'],
        cnqr: ['CN QR auth', 'Authorization code issuance and applyToken exchange.'],
        payments: ['MPP lab', 'Send the same payloads Alipay+ sends to your backend.'],
        settings: ['Scenario settings', 'Runtime overrides for reproducing client issues.'],
        docs: ['Integration notes', 'Flow, endpoints and copy-paste test recipes.']
    };

    // ---------------------------------------------------------------- utils

    function esc(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function short(value, max) {
        if (value == null) return '—';
        const text = String(value);
        const limit = max || 36;
        return text.length > limit ? text.slice(0, limit - 1) + '…' : text;
    }

    function pretty(value) {
        if (value == null || value === '') return '—';
        if (typeof value === 'string') {
            try { return JSON.stringify(JSON.parse(value), null, 2); } catch (e) { return value; }
        }
        try { return JSON.stringify(value, null, 2); } catch (e) { return String(value); }
    }

    function prettyInto(el, value) {
        if (!el) return;
        el.textContent = pretty(value);
    }

    function toneFor(status) {
        const value = String(status || '').toUpperCase();
        if (['SUCCESS', 'S', 'PAID', 'OK'].indexOf(value) >= 0) return 'success';
        if (['FAILED', 'F', 'ERROR', 'KYC_FAILED', 'USER_BALANCE_NOT_ENOUGH', 'CANCELLED',
            'ORDER_IS_CLOSED', 'PARAM_ILLEGAL', 'INVALID_AUTHORIZATION_CODE',
            'AUTHORIZATION_CODE_EXPIRED', 'INVALID_REFRESH_TOKEN', 'REFRESH_TOKEN_EXPIRED',
            'USER_NOT_EXIST', 'UNKNOWN_EXCEPTION', 'CODE_NOT_SUPPORTED', 'CODE_IDENTIFY_FAILED'].indexOf(value) >= 0) {
            return 'failed';
        }
        if (['PENDING', 'U', 'PUSH_READY', 'PAYMENT_IN_PROCESS', 'PROCESS_FAIL', 'PROCESSING', 'HANDLE_BY_PSP'].indexOf(value) >= 0) {
            return 'pending';
        }
        return '';
    }

    function resultCodeOf(body) {
        if (!body || typeof body !== 'object') return null;
        if (body.result && body.result.resultCode) return body.result.resultCode;
        if (body.resultCode) return body.resultCode;
        return null;
    }

    function messageOf(body, fallback) {
        if (!body) return fallback || '—';
        if (typeof body === 'string') return body;
        if (body.result && body.result.resultMessage) return body.result.resultMessage;
        if (body.message) return body.message;
        if (body.error) return body.error;
        return fallback || '—';
    }

    function toast(message, type) {
        const stack = $('#toast-stack');
        if (!stack) return;
        const node = document.createElement('div');
        node.className = 'toast ' + (type || '');
        node.textContent = message;
        stack.appendChild(node);
        setTimeout(() => {
            node.style.opacity = '0';
            node.style.transition = 'opacity .2s';
            setTimeout(() => node.remove(), 220);
        }, type === 'error' ? 6500 : 3500);
    }

    function copy(text, label) {
        if (!text) return;
        const done = () => toast((label || 'Copied') + ' to clipboard', 'success');
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text).then(done).catch(() => fallbackCopy(text, done));
        } else {
            fallbackCopy(text, done);
        }
    }

    function fallbackCopy(text, done) {
        const area = document.createElement('textarea');
        area.value = text;
        area.style.position = 'fixed';
        area.style.opacity = '0';
        document.body.appendChild(area);
        area.select();
        try { document.execCommand('copy'); done(); } catch (e) { toast('Copy failed', 'error'); }
        area.remove();
    }

    function apiBase() { return location.protocol + '//' + location.host; }

    function activeCustomer() {
        return $('#active-customer') ? $('#active-customer').value : '';
    }

    function prefillCustomer() {
        const id = activeCustomer();
        if (!id) return;
        $$('[data-customer]').forEach(input => {
            if (!input.value || input.dataset.autofilled === 'true') {
                input.value = id;
                input.dataset.autofilled = 'true';
            }
        });
    }

    // ------------------------------------------------------------------ api

    async function api(path, options) {
        const opts = options || {};
        const started = performance.now();
        let response;
        try {
            response = await fetch(path, {
                method: opts.method || 'GET',
                headers: opts.body ? { 'Content-Type': 'application/json' } : {},
                body: opts.body ? JSON.stringify(opts.body) : undefined
            });
        } catch (error) {
            const failure = { ok: false, status: 0, body: null, raw: '', duration: Math.round(performance.now() - started), networkError: error.message };
            if (!opts.quiet) toast('Cannot reach the backend: ' + error.message, 'error');
            return failure;
        }

        const raw = await response.text();
        let body = null;
        if (raw) {
            try { body = JSON.parse(raw); } catch (e) { body = raw; }
        }
        const result = {
            ok: response.ok,
            status: response.status,
            body: body,
            raw: raw,
            duration: Math.round(performance.now() - started)
        };
        if (!response.ok && !opts.quiet) {
            toast(response.status + ' · ' + messageOf(body, 'request failed'), 'error');
        }
        return result;
    }

    function setChip(el, text, tone) {
        if (!el) return;
        el.textContent = text;
        el.className = 'chip' + (tone ? ' ' + tone : '');
    }

    // ---------------------------------------------------------------- shell

    function currentUser() {
        try { return JSON.parse(localStorage.getItem(LS_USER) || 'null'); } catch (e) { return null; }
    }

    function enterApp(user) {
        $('#login-screen').classList.add('hidden');
        $('#app').classList.remove('hidden');
        const who = user && user.username ? user.username : 'demo';
        document.title = 'GoldPay · ' + who;
        boot();
    }

    function wireLogin() {
        $('#login-form').addEventListener('submit', async function (event) {
            event.preventDefault();
            const button = $('#login-submit');
            const errorBox = $('#login-error');
            errorBox.classList.remove('show');
            button.disabled = true;
            button.textContent = 'Signing in…';

            const result = await api('/api/login', {
                method: 'POST',
                body: {
                    username: $('#login-username').value.trim(),
                    password: $('#login-password').value
                }
            });

            button.disabled = false;
            button.textContent = 'Sign in';

            const body = result.body;
            if (result.ok && body && body.success) {
                const user = { username: body.user ? body.user.username : $('#login-username').value, balance: body.user ? body.user.balance : null };
                localStorage.setItem(LS_USER, JSON.stringify(user));
                enterApp(user);
                return;
            }
            errorBox.textContent = result.networkError || messageOf(body, 'Sign in failed');
            errorBox.classList.add('show');
        });

        $('#skip-login').addEventListener('click', function () {
            const user = { username: 'demo', balance: null };
            localStorage.setItem(LS_USER, JSON.stringify(user));
            enterApp(user);
        });

        $('#logout-btn').addEventListener('click', function () {
            localStorage.removeItem(LS_USER);
            location.reload();
        });
    }

    let booted = false;
    async function boot() {
        if (booted) return;
        booted = true;

        wireNav();
        wireOverview();
        wireScan();
        wireCodes();
        wireCnqr();
        wirePayments();
        wireTransactions();
        wireInspector();
        wireLogs();
        wireSettings();

        await loadUsers();
        await loadOverview();
        wireActiveCustomer();
        prefillCustomer();
        initPaymentDefaults();
        await loadSettings();
        route();
        startTrafficPolling();
        startLogPolling();

        setInterval(() => {
            if (state.view === 'overview') loadOverview(true);
        }, 15000);
    }

    function wireNav() {
        window.addEventListener('hashchange', route);
        $('#refresh-btn').addEventListener('click', refreshCurrent);
    }

    function navigate(view) {
        if (location.hash !== '#/' + view) {
            location.hash = '#/' + view;
        } else {
            route();
        }
    }

    function route() {
        const hash = (location.hash || '#/overview').replace(/^#\//, '');
        const view = VIEW_META[hash] ? hash : 'overview';
        state.view = view;

        $$('[data-view-panel]').forEach(panel => panel.classList.toggle('hidden', panel.dataset.viewPanel !== view));
        $$('.nav-link').forEach(link => link.classList.toggle('active', link.dataset.view === view));

        const meta = VIEW_META[view];
        $('#page-title').textContent = meta[0];
        $('#page-sub').textContent = meta[1];

        if (view !== 'scan') stopScanner();
        if (view !== 'codes') {
            if (state.codeStatusTimer) clearInterval(state.codeStatusTimer);
            state.codeStatusTimer = null;
        }

        if (view === 'overview') loadOverview(true);
        if (view === 'transactions') loadTransactions();
        if (view === 'inspector') loadTraffic();
        if (view === 'logs') openLogs();
        if (view === 'cnqr') loadAuthTables();
        if (view === 'settings') loadSettings();
        if (view === 'codes' && state.codes) checkCodeStatus(false);
    }

    function refreshCurrent() {
        switch (state.view) {
            case 'overview': loadOverview(); break;
            case 'transactions': loadTransactions(); break;
            case 'inspector': loadTraffic(); break;
            case 'logs': openLogs(); break;
            case 'cnqr': loadAuthTables(); break;
            case 'settings': loadSettings(); break;
            default: loadOverview(true); toast('Refreshed');
        }
    }

    async function loadUsers() {
        const result = await api('/api/portal/users', { quiet: true });
        state.users = Array.isArray(result.body) ? result.body : [];
        const select = $('#active-customer');
        const saved = localStorage.getItem(LS_CUSTOMER);
        select.innerHTML = state.users.map(user =>
            '<option value="' + esc(user.id) + '">' + esc(user.id) + ' · ' + esc(user.username) + '</option>'
        ).join('') || '<option value="">no users</option>';
        if (saved && state.users.some(user => user.id === saved)) {
            select.value = saved;
        } else if (state.users.length) {
            select.value = state.users[0].id;
            localStorage.setItem(LS_CUSTOMER, state.users[0].id);
        }
    }

    function wireActiveCustomer() {
        $('#active-customer').addEventListener('change', function () {
            localStorage.setItem(LS_CUSTOMER, this.value);
            $$('[data-customer]').forEach(input => {
                input.value = this.value;
                input.dataset.autofilled = 'true';
            });
        });
    }

    // ------------------------------------------------------------- overview

    function wireOverview() {
        // no controls other than refresh in the top bar
    }

    async function loadOverview(live) {
        const result = await api('/api/portal/overview', { quiet: true });
        if (!result.ok || !result.body) {
            setChip($('#server-chip'), 'offline', 'bad');
            return;
        }
        state.overview = result.body;
        const body = result.body;
        const counts = body.counts || {};
        setChip($('#server-chip'), 'online · ' + result.duration + ' ms', 'ok');

        $('#stat-transactions').textContent = counts.transactions == null ? '—' : counts.transactions;
        $('#stat-users').textContent = counts.users == null ? '—' : counts.users;
        $('#stat-codes').textContent = counts.recentAuthCodes == null ? '—' : counts.recentAuthCodes;
        $('#stat-tokens').textContent = counts.activeTokens == null ? '—' : counts.activeTokens;
        $('#stat-traffic').textContent = counts.capturedRequests == null ? '—' : counts.capturedRequests;

        $('#ov-client').textContent = body.clientId || '—';
        $('#ov-api').textContent = body.apiUrl || '—';
        $('#ov-mode').textContent = body.configuredMode || '—';
        $('#ov-settings-file').textContent = (body.settings && body.settings.file) || '—';
        $('#ov-server-time').textContent = body.serverTime || '—';

        $('#side-client').textContent = body.clientId || '—';
        const host = body.apiUrl ? body.apiUrl.replace(/^https?:\/\//, '').replace(/\/$/, '') : '—';
        $('#side-api').textContent = host;
        // The sidebar is narrow; keep the full host reachable on hover.
        $('#side-api').title = host;
        $('#side-mode').textContent = body.configuredMode || '—';

        renderScenario(body.settings || {});
        renderOverviewUsers();
        if (!live) loadLatestTransactions();
        else loadLatestTransactions(true);
    }

    function renderScenario(settings) {
        const items = [];
        const mode = settings.mode || 'PULL';
        items.push(['Mode', '<span class="pill info">' + esc(mode) + '</span>']);
        items.push(['Amount override', settings.amountOverrideEnabled
            ? '<span class="pill pending">ON · ' + esc(settings.amountOverrideValue || '?') + ' ' + esc(settings.amountOverrideCurrency || '') + '</span>'
            : '<span class="pill">off</span>']);
        items.push(['Forced result', settings.forceResultEnabled
            ? '<span class="pill failed">ON · ' + esc(settings.forceResultCode || 'PROCESS_FAIL') + '</span>'
            : '<span class="pill">off</span>']);
        items.push(['Fail next', settings.failNextPayments > 0
            ? '<span class="pill pending">' + esc(settings.failNextPayments) + ' payment(s)</span>'
            : '<span class="pill">0</span>']);
        items.push(['notifyPayment', settings.notifyEnabled
            ? '<span class="pill success">on · ' + esc(settings.notifyDelayMs) + ' ms</span>'
            : '<span class="pill">off</span>']);
        $('#ov-scenario').innerHTML = '<dl class="kv">' + items.map(item =>
            '<dt>' + esc(item[0]) + '</dt><dd>' + item[1] + '</dd>').join('') + '</dl>';
    }

    function renderOverviewUsers() {
        const tbody = $('#ov-users-body');
        if (!state.users.length) {
            tbody.innerHTML = '<tr><td colspan="4" class="empty">No users</td></tr>';
            return;
        }
        tbody.innerHTML = state.users.map(user =>
            '<tr>' +
            '<td class="mono">' + esc(user.id) + '</td>' +
            '<td>' + esc(user.username) + '</td>' +
            '<td class="num">' + esc(formatAmount(user.balance)) + '</td>' +
            '<td>' + (user.validAccount === 'Y' ? '<span class="pill success">yes</span>' : '<span class="pill">no</span>') + '</td>' +
            '</tr>'
        ).join('');
    }

    async function loadLatestTransactions(quiet) {
        const result = await api('/api/portal/transactions?limit=5', { quiet: !!quiet });
        const rows = Array.isArray(result.body) ? result.body : [];
        const tbody = $('#ov-latest-body');
        if (!rows.length) {
            tbody.innerHTML = '<tr><td colspan="4" class="empty">No transactions yet</td></tr>';
            return;
        }
        tbody.innerHTML = rows.map(row =>
            '<tr>' +
            '<td class="mono" title="' + esc(row.paymentRequestId) + '">' + esc(short(row.paymentRequestId, 20)) + '</td>' +
            '<td><span class="pill ' + toneFor(row.transactionStatus) + '">' + esc(row.transactionStatus) + '</span></td>' +
            '<td class="mono">' + esc(row.orderAmount) + ' ' + esc(row.orderCurrency) + '</td>' +
            '<td class="mono">' + esc(row.userId) + '</td>' +
            '</tr>'
        ).join('');
    }

    function formatAmount(value) {
        if (value == null || value === '') return '—';
        const number = Number(value);
        if (isNaN(number)) return String(value);
        return number.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    }

    // ----------------------------------------------------------------- scan

    function wireScan() {
        $('#scan-start').addEventListener('click', startScanner);
        $('#scan-stop').addEventListener('click', stopScanner);
        $('#scan-process').addEventListener('click', processScannedCode);
        $('#scan-code').addEventListener('keydown', function (event) {
            if ((event.metaKey || event.ctrlKey) && event.key === 'Enter') processScannedCode();
        });
    }

    async function startScanner() {
        const box = $('#scan-idle');
        if (!window.Html5Qrcode) {
            toast('html5-qrcode did not load (offline?). Paste the code instead.', 'error');
            return;
        }
        $('#scan-reader').classList.remove('hidden');
        box.classList.add('hidden');
        $('#scan-start').disabled = true;
        $('#scan-stop').disabled = false;
        try {
            state.scanner = new Html5Qrcode('scan-reader', { verbose: false });
            await state.scanner.start(
                { facingMode: 'environment' },
                { fps: 10, qrbox: { width: 240, height: 240 } },
                decoded => {
                    stopScanner();
                    $('#scan-code').value = decoded;
                    processScannedCode();
                },
                () => { /* per-frame misses are normal */ }
            );
            state.scanning = true;
        } catch (error) {
            toast('Camera failed: ' + error, 'error');
            stopScanner();
        }
    }

    async function stopScanner() {
        if (state.scanner && state.scanning) {
            try { await state.scanner.stop(); } catch (e) { /* already stopped */ }
            try { state.scanner.clear(); } catch (e) { /* noop */ }
        }
        state.scanner = null;
        state.scanning = false;
        $('#scan-reader').classList.add('hidden');
        $('#scan-idle').classList.remove('hidden');
        $('#scan-start').disabled = false;
        $('#scan-stop').disabled = true;
    }

    async function processScannedCode() {
        const codeValue = $('#scan-code').value.trim();
        const customerId = $('#scan-customer').value.trim() || activeCustomer();
        if (!codeValue) { toast('Paste a code first', 'error'); return; }
        if (!customerId) { toast('customerId is required', 'error'); return; }

        const button = $('#scan-process');
        button.disabled = true;
        button.textContent = 'Processing…';
        const result = await api('/api/payments/process-qr', {
            method: 'POST',
            body: { codeValue: codeValue, customerId: customerId }
        });
        button.disabled = false;
        button.textContent = 'Process code';
        renderScanResult(result, customerId);
    }

    function renderScanResult(result, customerId) {
        const panel = $('#scan-output');
        panel.classList.remove('hidden');
        const body = result.body || {};
        const status = body.status || (result.ok ? 'UNKNOWN' : 'ERROR');
        if (result.ok && status === 'PUSH_READY') {
            renderPushAmount(body, customerId, result);
            return;
        }
        const pill = $('#scan-status-pill');
        pill.textContent = status;
        pill.className = 'pill ' + toneFor(status);

        $('#scan-output-sub').textContent = result.ok
            ? 'Response from /api/payments/process-qr · ' + result.duration + ' ms'
            : 'Rejected with HTTP ' + result.status + ' · ' + result.duration + ' ms';

        const cells = [];
        function cell(label, value, mono) {
            cells.push('<div class="field"><label>' + esc(label) + '</label><div class="' + (mono ? 'mono' : '') + '">' + esc(value == null || value === '' ? '—' : value) + '</div></div>');
        }
        cell('Merchant', body.merchantName);
        cell('Order amount', body.orderAmount);
        cell('Pay to', body.totalToPay || body.payToAmount);
        cell('Exchange rate', body.exchangeRate);
        cell('Alipay+ discount', body.alipayDiscount);
        cell('paymentRequestId', body.paymentRequestId, true);

        if (!result.ok) {
            cell('resultCode', resultCodeOf(body), true);
            cell('message', messageOf(body), false);
        } else if (body.message) {
            cell('message', body.message, false);
        }
        if (body.transactionId) cell('transactionId', body.transactionId, true);
        $('#scan-summary').innerHTML = cells.join('');

        const actions = $('#scan-actions');
        actions.innerHTML = '';
        if (result.ok && body.paymentRequestId) {
            const pay = document.createElement('button');
            pay.className = 'btn btn-accent';
            pay.textContent = 'Confirm and pay';
            pay.addEventListener('click', () => confirmScannedPayment(body.paymentRequestId, customerId, pay, actions));
            actions.appendChild(pay);

            const cancel = document.createElement('button');
            cancel.className = 'btn btn-danger';
            cancel.textContent = 'Cancel order';
            cancel.addEventListener('click', () => cancelScannedPayment(body.paymentRequestId, cancel));
            actions.appendChild(cancel);
        }
        if (body.redirectUrl) {
            const link = document.createElement('a');
            link.className = 'btn';
            link.href = body.redirectUrl;
            link.target = '_blank';
            link.rel = 'noopener';
            link.textContent = 'Open redirect URL';
            actions.appendChild(link);
        }
        if (!actions.children.length) {
            actions.innerHTML = '<span class="tiny muted">No follow-up action for this result.</span>';
        }

        prettyInto($('#scan-raw'), result.body || result.raw);
        if (body.acDecodeConfig) {
            const details = document.createElement('details');
            details.className = 'mt-2';
            details.innerHTML = '<summary class="muted tiny" style="cursor:pointer">acDecodeConfig</summary>' +
                '<pre class="code-block mt-1">' + esc(pretty(body.acDecodeConfig)) + '</pre>';
            $('#scan-summary').appendChild(details);
        }
    }

    async function confirmScannedPayment(paymentRequestId, customerId, button, actions) {
        button.disabled = true;
        button.textContent = 'Paying…';
        const result = await api('/api/payments/scanQRPayment', {
            method: 'POST',
            body: { paymentRequestId: paymentRequestId }
        });
        button.disabled = false;
        button.textContent = 'Confirm and pay';

        const body = result.body || {};
        const ok = result.ok && (body.paymentResult === 'Payment successful' || resultCodeOf(body) === 'SUCCESS');
        const pill = $('#scan-status-pill');
        pill.textContent = result.ok ? (body.paymentResult || 'SUCCESS') : 'ERROR';
        pill.className = 'pill ' + (ok ? 'success' : 'failed');
        $('#scan-output-sub').textContent = result.ok
            ? 'scanQRPayment · ' + result.duration + ' ms'
            : 'scanQRPayment rejected with HTTP ' + result.status;

        const cells = [];
        function cell(label, value, mono) {
            cells.push('<div class="field"><label>' + esc(label) + '</label><div class="' + (mono ? 'mono' : '') + '">' + esc(value == null || value === '' ? '—' : value) + '</div></div>');
        }
        cell('paymentResult', body.paymentResult || (result.ok ? 'SUCCESS' : 'FAILED'));
        cell('paymentId', body.paymentId, true);
        cell('customerId', body.customerId || customerId, true);
        cell('orderAmount', body.orderAmount);
        cell('payToAmount', body.payToAmount);
        cell('exchangeRate', body.exchangeRate);
        cell('aPlusDiscount', body.aPlusDiscount);
        if (!result.ok) {
            cell('resultCode', resultCodeOf(body), true);
            cell('message', messageOf(body));
        }
        $('#scan-summary').innerHTML = cells.join('');
        actions.innerHTML = ok
            ? '<a class="btn btn-primary" href="#/transactions">View in transactions</a>'
            : '<button class="btn" type="button" id="scan-reset">Start a new scan</button>';
        const reset = $('#scan-reset');
        if (reset) {
            reset.addEventListener('click', function () {
                $('#scan-output').classList.add('hidden');
                $('#scan-code').value = '';
            });
        }
        prettyInto($('#scan-raw'), result.body || result.raw);
        if (ok) toast('Payment completed', 'success');
        loadOverview(true);
        loadUsers();
    }

    async function cancelScannedPayment(paymentRequestId, button) {
        if (!confirm('Cancel this order? It will be marked CANCELLED.')) return;
        button.disabled = true;
        const result = await api('/api/cancel', {
            method: 'POST',
            body: { paymentRequestId: paymentRequestId }
        });
        button.disabled = false;
        toast(result.ok ? 'Order cancelled' : 'Cancel failed', result.ok ? 'success' : 'error');
        loadOverview(true);
    }

    // ----------------------------------------------------------- push mode

    function nowIso() {
        const d = new Date(Date.now() + 8 * 3600e3);
        const p = n => String(n).padStart(2, '0');
        return d.getUTCFullYear() + '-' + p(d.getUTCMonth() + 1) + '-' + p(d.getUTCDate()) +
            'T' + p(d.getUTCHours()) + ':' + p(d.getUTCMinutes()) + ':' + p(d.getUTCSeconds()) + '+08:00';
    }

    /**
     * GoldPay's own amount page for push mode. userInitiatedPay has already
     * decoded the code; the payer types the amount here (entry codes) or reviews
     * the fixed one (order codes), then the page calls pushPayment.
     */
    function renderPushAmount(body, customerId, result) {
        $('#scan-output').classList.remove('hidden');
        const pill = $('#scan-status-pill');
        pill.textContent = 'PUSH_READY';
        pill.className = 'pill pending';
        $('#scan-output-sub').textContent =
            'userInitiatedPay decoded · GoldPay amount page · ' + result.duration + ' ms';

        const currency = body.paymentCurrency || body.payToCurrency || '';
        const editable = body.amountEditable !== false;
        const prefill = body.paymentAmountValue || body.payToAmountValue || '';
        const cells = [];
        function cell(label, value, mono) {
            cells.push('<div class="field"><label>' + esc(label) + '</label><div class="' +
                (mono ? 'mono' : '') + '">' + esc(value == null || value === '' ? '—' : value) + '</div></div>');
        }
        cell('Merchant', body.merchantName);
        cell('Order amount', body.orderAmount);
        cell('Payment currency', currency);
        if (body.minAmountValue) cell('Minimum', body.minAmountValue + ' ' + currency);
        if (body.maxAmountValue) cell('Maximum', body.maxAmountValue + ' ' + currency);
        cell('Wallet pays', body.payToAmountValue
            ? body.payToAmountValue + ' ' + (body.payToCurrency || currency) : '—');
        cell('Exchange rate', body.exchangeRate);
        cell('paymentRequestId', body.paymentRequestId, true);
        cell('paymentId', body.pushPaymentId, true);
        cell('Expires', body.paymentExpiryTime);
        cells.push('<div class="field"><label>Amount ' + esc(currency ? '(' + currency + ')' : '') + '</label>' +
            '<input id="push-amount" type="text" inputmode="decimal" value="' + esc(prefill) + '"' +
            (editable ? '' : ' readonly title="This code has a fixed amount"') + '></div>');
        $('#scan-summary').innerHTML = cells.join('');

        const actions = $('#scan-actions');
        actions.innerHTML = '';
        const send = document.createElement('button');
        send.className = 'btn btn-accent';
        send.textContent = 'Send pushPayment';
        send.addEventListener('click', () => sendPushPayment(body, customerId, send));
        actions.appendChild(send);

        prettyInto($('#scan-raw'), result.body || result.raw);
    }

    async function sendPushPayment(prepared, customerId, button) {
        const input = $('#push-amount');
        const amount = input ? input.value.trim() : (prepared.paymentAmountValue || prepared.payToAmountValue || '');
        const currency = prepared.paymentCurrency || prepared.payToCurrency || '';
        if (!amount) { toast('Enter an amount first', 'error'); return; }

        button.disabled = true;
        button.textContent = 'Sending…';
        const result = await api('/api/payments/push', {
            method: 'POST',
            body: {
                paymentId: prepared.pushPaymentId,
                paymentRequestId: prepared.paymentRequestId,
                customerId: customerId,
                amount: amount,
                currency: currency
            }
        });
        button.disabled = false;
        button.textContent = 'Send pushPayment';

        const context = {
            pushPaymentId: prepared.pushPaymentId,
            paymentRequestId: prepared.paymentRequestId,
            currency: currency,
            amount: amount
        };
        showPushState(result.body || {}, context, result.ok ? 'pushPayment' : 'pushPayment rejected', result);
        loadOverview(true);
    }

    function showPushState(pushBody, context, label, result) {
        $('#scan-output').classList.remove('hidden');
        const status = pushBody.status || (result && result.ok ? 'PENDING' : 'ERROR');
        const pill = $('#scan-status-pill');
        pill.textContent = status;
        pill.className = 'pill ' + toneFor(status);
        $('#scan-output-sub').textContent = (label || 'Push status') +
            (result && result.duration != null ? ' · ' + result.duration + ' ms' : '');

        const cells = [];
        function cell(title, value, mono) {
            cells.push('<div class="field"><label>' + esc(title) + '</label><div class="' +
                (mono ? 'mono' : '') + '">' + esc(value == null || value === '' ? '—' : value) + '</div></div>');
        }
        const raw = pushBody.result || {};
        cell('Status', status, true);
        cell('Amount', (pushBody.amount || context.amount) + ' ' + (pushBody.currency || context.currency));
        cell('paymentId', pushBody.paymentId || context.pushPaymentId, true);
        cell('paymentRequestId', pushBody.paymentRequestId || context.paymentRequestId, true);
        if (raw.resultCode) {
            cell('Alipay+ result', raw.resultCode + ' ' + (raw.resultStatus || '') +
                (raw.resultMessage ? ' · ' + raw.resultMessage : ''), true);
        }
        cell('Message', pushBody.message);
        cell('paymentTime', pushBody.paymentTime);
        $('#scan-summary').innerHTML = cells.join('');
        prettyInto($('#scan-raw'), pushBody);

        renderPushActions(pushBody, context, result);
        if (status === 'PENDING' && result && result.ok) {
            pollPushStatus(context, 0);
        }
    }

    function renderPushActions(pushBody, context, result) {
        const actions = $('#scan-actions');
        actions.innerHTML = '';
        const status = pushBody.status || '';
        function addButton(text, handler, style) {
            const button = document.createElement('button');
            button.className = 'btn' + (style ? ' ' + style : '');
            button.type = 'button';
            button.textContent = text;
            button.addEventListener('click', handler);
            actions.appendChild(button);
            return button;
        }

        if (status === 'PENDING') {
            addButton('Check with Alipay+', () => inquirePush(context));
            addButton('Simulate notify: SUCCESS', () => simulateNotifyPush(context, true), 'btn-accent');
            addButton('Simulate notify: FAILURE', () => simulateNotifyPush(context, false), 'btn-danger');
        } else if (status === 'SUCCESS') {
            const link = document.createElement('a');
            link.className = 'btn btn-primary';
            link.href = '#/transactions';
            link.textContent = 'View in transactions';
            actions.appendChild(link);
        }
        if (status !== 'PENDING') {
            addButton('Start a new scan', () => {
                $('#scan-output').classList.add('hidden');
                $('#scan-code').value = '';
            });
        }
        if (!actions.children.length) {
            actions.innerHTML = '<span class="tiny muted">' + esc(messageOf(pushBody)) + '</span>';
        }
    }

    function pollPushStatus(context, attempt) {
        if (state.pushPoll) clearTimeout(state.pushPoll);
        if (attempt >= 20) return;
        state.pushPoll = setTimeout(async () => {
            if ($('#scan-output').classList.contains('hidden')) return;
            const result = await api('/api/payments/push/' + encodeURIComponent(context.pushPaymentId), { quiet: true });
            if (!result.ok) return;
            const body = result.body || {};
            if (body.status && body.status !== 'PENDING') {
                showPushState(body, context, 'push status', result);
                loadOverview(true);
                loadUsers();
            } else {
                showPushState(body, context, 'push status', result);
                pollPushStatus(context, attempt + 1);
            }
        }, 2000);
    }

    async function inquirePush(context) {
        const result = await api('/api/payments/push/inquiry', {
            method: 'POST',
            body: { paymentId: context.pushPaymentId }
        });
        if (!result.ok) {
            toast('inquiryPushPayment failed: ' + messageOf(result.body), 'error');
            prettyInto($('#scan-raw'), result.body || result.raw);
            return;
        }
        showPushState(result.body || {}, context, 'inquiryPushPayment', result);
    }

    async function simulateNotifyPush(context, success) {
        const result = await api('/api/notifyPushPayment', {
            method: 'POST',
            body: {
                paymentId: context.pushPaymentId,
                paymentRequestId: context.paymentRequestId,
                paymentTime: nowIso(),
                paymentResult: success
                    ? { resultStatus: 'S', resultCode: 'SUCCESS', resultMessage: 'Success' }
                    : { resultStatus: 'F', resultCode: 'PROCESS_FAIL', resultMessage: 'Simulated failure' }
            }
        });
        toast(result.ok ? 'notifyPushPayment acknowledged' : 'notifyPushPayment rejected',
            result.ok ? 'success' : 'error');
        const status = await api('/api/payments/push/' + encodeURIComponent(context.pushPaymentId), { quiet: true });
        if (status.ok) showPushState(status.body || {}, context, 'notifyPushPayment → local status', status);
        loadOverview(true);
        loadUsers();
    }

    // ---------------------------------------------------------------- codes

    function wireCodes() {
        $('#code-generate').addEventListener('click', generateCodes);
        $('#code-check').addEventListener('click', () => checkCodeStatus(true));
        $('#code-prev').addEventListener('click', () => showCode(-1));
        $('#code-next').addEventListener('click', () => showCode(1));
        $('#code-copy').addEventListener('click', () => {
            if (state.codes && state.codes.list[state.codes.index]) copy(state.codes.list[state.codes.index].paymentCode, 'Code copied');
        });
    }

    async function generateCodes() {
        const customerId = $('#code-customer').value.trim() || activeCustomer();
        const button = $('#code-generate');
        const errorBox = $('#codes-error');
        errorBox.style.display = 'none';
        if (!customerId) { toast('customerId is required', 'error'); return; }

        button.disabled = true;
        button.textContent = 'Generating…';
        const result = await api('/api/payment/generate', {
            method: 'POST',
            body: {
                region: $('#code-region').value.trim() || 'MY',
                customerId: customerId,
                codeQuantity: $('#code-qty').value.trim() || '3',
                env: { deviceTokenId: $('#code-device').value.trim() || customerId }
            }
        });
        button.disabled = false;
        button.textContent = 'Generate codes';

        const body = result.body || {};
        const code = resultCodeOf(body);
        if (!result.ok || code !== 'SUCCESS' || !body.paymentCodeInfoList || !body.paymentCodeInfoList.length) {
            errorBox.style.display = 'block';
            errorBox.innerHTML = '<strong>Code generation failed.</strong> ' +
                esc(messageOf(body, result.networkError || ('HTTP ' + result.status))) +
                (body.result ? ' <span class="mono tiny">(' + esc(body.result.resultCode) + ')</span>' : '');
            return;
        }

        stopCodeTimers();
        state.codes = { list: body.paymentCodeInfoList, index: 0, customerId: customerId, raw: body };
        $('#codes-result').classList.remove('hidden');
        renderCode();
        startCodeRotation();
        checkCodeStatus(false);
        toast(body.paymentCodeInfoList.length + ' code(s) generated', 'success');
    }

    function renderCode() {
        const current = state.codes.list[state.codes.index];
        if (!current) return;
        $('#code-index').textContent = 'Code ' + (state.codes.index + 1) + ' of ' + state.codes.list.length +
            ' · customer ' + state.codes.customerId;
        $('#code-text').textContent = current.paymentCode;
        $('#code-validity').textContent = current.codeExpiryTime ? 'expires ' + current.codeExpiryTime : '';

        const qrTarget = $('#code-qr');
        qrTarget.innerHTML = '';
        if (window.QRCode) {
            try {
                new QRCode(qrTarget, {
                    text: current.paymentCode,
                    width: 180,
                    height: 180,
                    colorDark: '#000000',
                    colorLight: '#ffffff',
                    correctLevel: QRCode.CorrectLevel.H
                });
            } catch (e) {
                qrTarget.textContent = current.paymentCode;
            }
        } else {
            qrTarget.innerHTML = '<div class="mono tiny" style="word-break:break-all;text-align:center">' + esc(current.paymentCode) + '</div>';
        }

        const barcode = $('#code-barcode');
        barcode.innerHTML = '';
        if (window.JsBarcode) {
            try {
                JsBarcode(barcode, current.paymentCode, {
                    format: 'CODE128', lineColor: '#000', width: 1.6, height: 64, displayValue: false, margin: 4
                });
            } catch (e) {
                barcode.outerHTML = '<div class="mono tiny" id="code-barcode">' + esc(current.paymentCode) + '</div>';
            }
        }
        prettyInto($('#code-raw'), state.codes.raw);
    }

    function showCode(delta) {
        if (!state.codes || !state.codes.list.length) return;
        const size = state.codes.list.length;
        state.codes.index = (state.codes.index + delta + size) % size;
        renderCode();
        checkCodeStatus(false);
    }

    function startCodeRotation() {
        stopCodeTimers();
        state.codeRotationTimer = setInterval(() => {
            if (state.view !== 'codes' || !state.codes) return;
            if (state.codes.list.length > 1) showCode(1);
        }, 30000);
        state.codeExpiryTimer = setInterval(() => {
            if (state.view !== 'codes' || !state.codes) return;
            const current = state.codes.list[state.codes.index];
            if (!current || !current.codeExpiryTime) return;
            const left = Math.ceil((new Date(current.codeExpiryTime).getTime() - Date.now()) / 1000);
            const el = $('#code-validity');
            if (el) el.textContent = left > 0 ? 'expires in ' + left + 's' : 'expired';
        }, 1000);
    }

    function stopCodeTimers() {
        if (state.codeRotationTimer) clearInterval(state.codeRotationTimer);
        if (state.codeExpiryTimer) clearInterval(state.codeExpiryTimer);
        if (state.codeStatusTimer) clearInterval(state.codeStatusTimer);
        state.codeRotationTimer = null;
        state.codeExpiryTimer = null;
        state.codeStatusTimer = null;
    }

    function startCodeStatusPolling() {
        if (state.codeStatusTimer) clearInterval(state.codeStatusTimer);
        let attempts = 0;
        state.codeStatusTimer = setInterval(() => {
            attempts += 1;
            if (state.view !== 'codes' || !state.codes || attempts > 60) {
                if (state.codeStatusTimer) clearInterval(state.codeStatusTimer);
                state.codeStatusTimer = null;
                return;
            }
            checkCodeStatus(false);
        }, 5000);
    }

    async function checkCodeStatus(manual) {
        if (!state.codes) return;
        const current = state.codes.list[state.codes.index];
        if (!current) return;
        const result = await api('/api/payment/status/' + encodeURIComponent(current.paymentCode), { quiet: !manual });
        const code = resultCodeOf(result.body);
        const pill = $('#code-status');
        const label = code || (result.ok ? 'PENDING' : 'ERROR');
        pill.textContent = label;
        pill.className = 'pill ' + toneFor(label);
        if (manual) toast('Status: ' + label, result.ok ? 'success' : 'error');
        if (label === 'SUCCESS' || label === 'FAILED') {
            if (state.codeStatusTimer) clearInterval(state.codeStatusTimer);
            state.codeStatusTimer = null;
        } else if (!state.codeStatusTimer) {
            startCodeStatusPolling();
        }
    }

    // ----------------------------------------------------------------- cnqr

    function wireCnqr() {
        $('#cnqr-issue').addEventListener('click', issueAuthCode);
        $('#cnqr-exchange').addEventListener('click', exchangeAuthCode);
        $('#cnqr-refresh-tables').addEventListener('click', loadAuthTables);
        $('#cnqr-copy').addEventListener('click', () => copy($('#cnqr-code').value, 'Auth code copied'));
        $('#cnqr-grant').addEventListener('change', function () {
            $('#cnqr-refresh-row').classList.toggle('hidden', this.value !== 'REFRESH_TOKEN');
        });
        $('#cnqr-clear').addEventListener('click', async function () {
            if (!confirm('Clear every auth code and token held in memory?')) return;
            const result = await api('/api/authCode/store', { method: 'DELETE' });
            toast(result.ok ? 'Auth code store cleared' : 'Clear failed', result.ok ? 'success' : 'error');
            loadAuthTables();
            loadOverview(true);
        });
    }

    async function issueAuthCode() {
        const customerId = $('#cnqr-customer').value.trim() || activeCustomer();
        if (!customerId) { toast('customerId is required', 'error'); return; }
        const scopes = $('#cnqr-scopes').value.split(',').map(s => s.trim()).filter(Boolean);
        const body = { customerId: customerId };
        if ($('#cnqr-client').value.trim()) body.authClientId = $('#cnqr-client').value.trim();
        if (scopes.length) body.scopes = scopes;

        const button = $('#cnqr-issue');
        button.disabled = true;
        button.textContent = 'Issuing…';
        const result = await api('/api/authCode', { method: 'POST', body: body });
        button.disabled = false;
        button.textContent = 'Issue auth code';

        const response = result.body || {};
        const code = resultCodeOf(response);
        const pill = $('#cnqr-result-pill');
        pill.textContent = code || (result.ok ? 'SUCCESS' : 'ERROR');
        pill.className = 'pill ' + toneFor(code || (result.ok ? 'SUCCESS' : 'ERROR'));
        $('#cnqr-result-sub').textContent = 'POST /api/authCode · ' + result.duration + ' ms';
        prettyInto($('#cnqr-issue-raw'), response);

        if (!result.ok || code !== 'SUCCESS' || !response.authCode) {
            toast('Auth code failed: ' + messageOf(response), 'error');
            return;
        }

        $('#cnqr-code').value = response.authCode;
        $('#cnqr-authcode').value = response.authCode;
        $('#cnqr-code-out').classList.remove('hidden');
        startAuthCodeCountdown(response.expiresAt, response.expiresIn);
        loadAuthTables();
        loadOverview(true);
        toast('Auth code issued', 'success');
    }

    function startAuthCodeCountdown(expiresAt, expiresIn) {
        if (state.authCodeTimer) clearInterval(state.authCodeTimer);
        const target = expiresAt ? new Date(expiresAt).getTime() : Date.now() + (Number(expiresIn || 300) * 1000);
        const tick = () => {
            const left = Math.max(0, Math.round((target - Date.now()) / 1000));
            const el = $('#cnqr-expiry');
            if (el) {
                el.textContent = left > 0
                    ? 'Single use · expires in ' + left + 's (' + (expiresAt || '') + ')'
                    : 'Expired. Issue a new code.';
            }
            if (left <= 0 && state.authCodeTimer) {
                clearInterval(state.authCodeTimer);
                state.authCodeTimer = null;
            }
        };
        tick();
        state.authCodeTimer = setInterval(tick, 1000);
    }

    async function exchangeAuthCode() {
        const grantType = $('#cnqr-grant').value;
        const body = { grantType: grantType };
        if (grantType === 'REFRESH_TOKEN') {
            body.refreshToken = $('#cnqr-refresh').value.trim();
            if (!body.refreshToken) { toast('refreshToken is required', 'error'); return; }
        } else {
            body.authCode = $('#cnqr-authcode').value.trim();
            if (!body.authCode) { toast('authCode is required — issue one first', 'error'); return; }
        }
        const psp = $('#cnqr-psp').value.trim();
        if (psp) { body.pspId = psp; body.acquirerId = psp; }

        const button = $('#cnqr-exchange');
        button.disabled = true;
        button.textContent = 'Exchanging…';
        const result = await api('/aps/api/v1/authorizations/applyToken', { method: 'POST', body: body });
        button.disabled = false;
        button.textContent = 'Call applyToken';

        const response = result.body || {};
        const code = resultCodeOf(response);
        const pill = $('#cnqr-result-pill');
        pill.textContent = code || (result.ok ? 'SUCCESS' : 'ERROR');
        pill.className = 'pill ' + toneFor(code || (result.ok ? 'SUCCESS' : 'ERROR'));
        $('#cnqr-result-sub').textContent = 'applyToken · ' + result.duration + ' ms';
        prettyInto($('#cnqr-token-raw'), response);

        if (!result.ok || code !== 'SUCCESS' || !response.accessToken) {
            toast('applyToken failed: ' + messageOf(response), 'error');
            return;
        }

        $('#cnqr-token-out').classList.remove('hidden');
        $('#cnqr-customer-out').textContent = response.customerId || '—';
        $('#cnqr-access').textContent = response.accessToken;
        $('#cnqr-access-exp').textContent = response.accessTokenExpiryTime || '—';
        $('#cnqr-refresh-token').textContent = response.refreshToken || '—';
        $('#cnqr-refresh-exp').textContent = response.refreshTokenExpiryTime || '—';
        loadAuthTables();
        loadOverview(true);
        toast('Token pair issued for ' + (response.customerId || 'customer'), 'success');
    }

    async function loadAuthTables() {
        const codes = await api('/api/authCode/recent?limit=10', { quiet: true });
        const codeBody = codes.body || {};
        const codeRows = codeBody.codes || [];
        $('#recent-codes-body').innerHTML = codeRows.length ? codeRows.map(row =>
            '<tr>' +
            '<td class="mono">' + esc(row.authCode) + '</td>' +
            '<td class="mono">' + esc(row.customerId) + '</td>' +
            '<td class="mono tiny">' + esc(row.expiresAt) + '</td>' +
            '<td>' + (row.used ? '<span class="pill">used</span>' : '<span class="pill success">live</span>') + '</td>' +
            '</tr>'
        ).join('') : '<tr><td colspan="4" class="empty">No codes issued yet</td></tr>';

        const tokens = await api('/api/authCode/tokens?limit=10', { quiet: true });
        const tokenRows = (tokens.body || {}).tokens || [];
        $('#recent-tokens-body').innerHTML = tokenRows.length ? tokenRows.map(row =>
            '<tr>' +
            '<td class="mono">' + esc(row.accessToken) + '</td>' +
            '<td class="mono">' + esc(row.refreshToken) + '</td>' +
            '<td class="mono">' + esc(row.customerId) + '</td>' +
            '<td class="mono tiny">' + esc(row.accessTokenExpiryTime) + '</td>' +
            '<td>' + (row.revoked ? '<span class="pill failed">yes</span>' : '<span class="pill success">no</span>') + '</td>' +
            '</tr>'
        ).join('') : '<tr><td colspan="5" class="empty">No token pairs issued yet</td></tr>';
    }

    // ------------------------------------------------------------- payments

    const PAY_BUILDER_FIELDS = ['pay-reqid', 'pay-reforder', 'pay-customer', 'pay-amount', 'pay-currency',
        'pay-payto', 'pay-payto-currency', 'pay-surcharge', 'pay-surcharge-currency', 'pay-merchant',
        'pay-mcc', 'pay-region', 'pay-method-type', 'pay-method-id', 'pay-acquirer', 'pay-psp'];

    function wirePayments() {
        PAY_BUILDER_FIELDS.forEach(id => {
            const el = document.getElementById(id);
            if (el) el.addEventListener('input', updatePayPreview);
        });
        $('#pay-genid').addEventListener('click', function () {
            initPaymentDefaults(true);
            updatePayPreview();
        });
        $('#pay-send').addEventListener('click', () => sendPay('/api/pay', 'Payment'));
        $('#pay-inquiry').addEventListener('click', () => sendPay('/api/inquiryPayment', 'Inquiry'));
        $('#pay-cancel').addEventListener('click', sendCancel);
        $('#pay-refund').addEventListener('click', sendRefund);
        $('#pay-status').addEventListener('click', checkPayStatus);
    }

    function newId(prefix) {
        const stamp = new Date().toISOString().replace(/[-:.TZ]/g, '').slice(0, 14);
        return prefix + stamp + Math.floor(Math.random() * 900 + 100);
    }

    function initPaymentDefaults(regenerate) {
        const requestField = $('#pay-reqid');
        if (regenerate || !requestField.value) {
            requestField.value = newId('pay-');
            $('#pay-reforder').value = newId('order-');
            $('#pay-method-id').value = $('#pay-reqid').value;
        }
        updatePayPreview();
    }

    function optionalAmount(valueId, currencyId) {
        const value = $(valueId).value.trim();
        if (!value) return null;
        return { value: value, currency: $(currencyId).value.trim() || 'USD' };
    }

    function buildPayRequest() {
        const customerId = $('#pay-customer').value.trim() || activeCustomer() || '12344321';
        const body = {
            paymentRequestId: $('#pay-reqid').value.trim(),
            acquirerId: $('#pay-acquirer').value.trim(),
            pspId: $('#pay-psp').value.trim(),
            order: {
                referenceOrderId: $('#pay-reforder').value.trim(),
                orderDescription: 'GoldPay demo payment',
                orderAmount: { value: $('#pay-amount').value.trim(), currency: $('#pay-currency').value.trim() },
                merchant: {
                    referenceMerchantId: 'GOLDPAY_DEMO_MERCHANT',
                    merchantName: $('#pay-merchant').value.trim(),
                    merchantMCC: $('#pay-mcc').value.trim(),
                    merchantAddress: { region: $('#pay-region').value.trim(), city: 'Kuala Lumpur' }
                },
                goods: [{
                    referenceGoodsId: 'sku-demo-1',
                    goodsName: 'Demo item',
                    goodsUnitAmount: { value: $('#pay-amount').value.trim(), currency: $('#pay-currency').value.trim() }
                }]
            },
            paymentAmount: { value: $('#pay-amount').value.trim(), currency: $('#pay-currency').value.trim() },
            paymentMethod: {
                paymentMethodType: $('#pay-method-type').value.trim() || 'ALIPAY_CN',
                paymentMethodId: $('#pay-method-id').value.trim() || $('#pay-reqid').value.trim(),
                customerId: customerId
            },
            paymentFactor: { isInStorePayment: 'false' }
        };
        const payTo = optionalAmount('#pay-payto', '#pay-payto-currency');
        if (payTo) body.payToAmount = payTo;
        const surcharge = optionalAmount('#pay-surcharge', '#pay-surcharge-currency');
        // A zero surcharge is the same as no surcharge; keeping it out of the
        // body makes the preview match what a normal A+ request looks like.
        if (surcharge && Number(surcharge.value) !== 0) body.surchargeInfo = { surchargeAmount: surcharge };
        return body;
    }

    function updatePayPreview() {
        const preview = $('#pay-preview');
        if (preview) preview.textContent = pretty(buildPayRequest());
    }

    async function sendPay(path, label) {
        const body = buildPayRequest();
        if (!body.paymentRequestId || !body.order.referenceOrderId) {
            toast('paymentRequestId and referenceOrderId are required', 'error');
            return;
        }
        const button = path === '/api/pay' ? $('#pay-send') : $('#pay-inquiry');
        button.disabled = true;
        const result = await api(path, { method: 'POST', body: body });
        button.disabled = false;
        state.lastPayment = body;
        renderPaymentResult(result, label, path);
        loadOverview(true);
        loadUsers();
    }

    async function sendCancel() {
        const requestId = $('#pay-reqid').value.trim();
        if (!requestId) { toast('paymentRequestId is required', 'error'); return; }
        if (!confirm('Cancel ' + requestId + '?')) return;
        const result = await api('/api/cancel', {
            method: 'POST',
            body: {
                paymentRequestId: requestId,
                acquirerId: $('#pay-acquirer').value.trim(),
                pspId: $('#pay-psp').value.trim()
            }
        });
        renderPaymentResult(result, 'Cancel', '/api/cancel');
        loadOverview(true);
    }

    async function sendRefund() {
        const requestId = $('#pay-reqid').value.trim();
        if (!requestId) { toast('paymentRequestId is required', 'error'); return; }
        const value = $('#pay-amount').value.trim();
        const currency = $('#pay-currency').value.trim();
        if (!confirm('Refund ' + value + ' ' + currency + ' for ' + requestId + '?')) return;
        const result = await api('/api/refund', {
            method: 'POST',
            body: {
                paymentRequestId: requestId,
                acquirerId: $('#pay-acquirer').value.trim(),
                pspId: $('#pay-psp').value.trim(),
                refundRequestId: newId('refund-'),
                refundAmount: { value: value, currency: currency },
                refundFromAmount: { value: $('#pay-payto').value.trim() || value, currency: $('#pay-payto-currency').value.trim() || currency }
            }
        });
        renderPaymentResult(result, 'Refund', '/api/refund');
        loadOverview(true);
        loadUsers();
    }

    async function checkPayStatus() {
        const id = $('#pay-method-id').value.trim() || $('#pay-reqid').value.trim();
        if (!id) { toast('paymentMethodId is required', 'error'); return; }
        const result = await api('/api/payment/status/' + encodeURIComponent(id));
        renderPaymentResult(result, 'Status', 'GET /api/payment/status');
    }

    function renderPaymentResult(result, label, path) {
        const body = result.body || {};
        const code = resultCodeOf(body);
        const pill = $('#pay-result-pill');
        pill.textContent = code || (result.ok ? 'OK' : 'HTTP ' + result.status);
        pill.className = 'pill ' + toneFor(code || (result.ok ? 'SUCCESS' : 'ERROR'));
        $('#pay-result-sub').textContent = label + ' · ' + path + ' · ' + result.duration + ' ms';

        const kv = [];
        function row(key, value, mono) {
            if (value == null || value === '') return;
            kv.push('<dt>' + esc(key) + '</dt><dd' + (mono ? '' : ' class="plain"') + '>' + esc(value) + '</dd>');
        }
        row('resultCode', code, true);
        row('resultMessage', messageOf(body));
        row('paymentId', body.paymentId, true);
        row('paymentRequestId', body.paymentRequestId, true);
        row('customerId', body.customerId, true);
        row('paymentResult', body.paymentResult);
        row('paymentAmount', body.paymentAmount && body.paymentAmount.value, true);
        row('payToAmount', body.payToAmount && body.payToAmount.value, true);
        row('HTTP', result.status, true);
        $('#pay-result-kv').innerHTML = kv.length ? '<dl class="kv">' + kv.join('') + '</dl>' : '';
        prettyInto($('#pay-raw'), body || result.raw);
    }

    // --------------------------------------------------------- transactions

    function wireTransactions() {
        $('#tx-refresh').addEventListener('click', loadTransactions);
        $('#tx-status').addEventListener('change', loadTransactions);
        $('#tx-clear-filters').addEventListener('click', function () {
            $('#tx-status').value = '';
            $('#tx-reqid').value = '';
            $('#tx-limit').value = '50';
            loadTransactions();
        });
        $('#tx-reqid').addEventListener('keydown', event => {
            if (event.key === 'Enter') loadTransactions();
        });
    }

    async function loadTransactions() {
        const params = new URLSearchParams();
        params.set('limit', $('#tx-limit').value || '50');
        if ($('#tx-status').value) params.set('status', $('#tx-status').value);
        if ($('#tx-reqid').value.trim()) params.set('paymentRequestId', $('#tx-reqid').value.trim());

        const result = await api('/api/portal/transactions?' + params.toString(), { quiet: true });
        const rows = Array.isArray(result.body) ? result.body : [];
        $('#tx-count').textContent = rows.length + ' row(s)';
        const tbody = $('#tx-body');
        if (!rows.length) {
            tbody.innerHTML = '<tr><td colspan="10" class="empty">No matching transactions</td></tr>';
            return;
        }
        tbody.innerHTML = rows.map(row =>
            '<tr>' +
            '<td class="mono">' + esc(row.transactionId) + '</td>' +
            '<td class="mono tiny">' + esc(row.initialTransactionDate) + '</td>' +
            '<td class="mono" title="' + esc(row.paymentRequestId) + '">' + esc(short(row.paymentRequestId, 22)) + '</td>' +
            '<td>' + esc(row.transactionType) + '</td>' +
            '<td><span class="pill ' + toneFor(row.transactionStatus) + '">' + esc(row.transactionStatus) + '</span></td>' +
            '<td class="mono">' + esc(row.userId) + '</td>' +
            '<td class="mono">' + esc(row.orderAmount) + ' ' + esc(row.orderCurrency) + '</td>' +
            '<td class="mono">' + esc(row.payToAmount) + ' ' + esc(row.payToAmountCurrency) + '</td>' +
            '<td>' + esc(row.merchantName) + '</td>' +
            '<td class="tiny muted">' + esc(row.paymentDescription) + '</td>' +
            '</tr>'
        ).join('');
    }

    // ------------------------------------------------------------ inspector

    function wireInspector() {
        $('#tr-refresh').addEventListener('click', loadTraffic);
        $('#tr-clear').addEventListener('click', clearTraffic);
        $('#tr-filter').addEventListener('input', renderTraffic);
        $('#tr-auto').addEventListener('change', startTrafficPolling);
    }

    function startTrafficPolling() {
        if (state.trafficTimer) clearInterval(state.trafficTimer);
        state.trafficTimer = setInterval(() => {
            if (state.view === 'inspector' && $('#tr-auto').checked) loadTraffic(true);
        }, 3000);
    }

    async function loadTraffic(quiet) {
        const result = await api('/api/portal/traffic?limit=100', { quiet: true });
        const body = result.body || {};
        state.traffic = body.entries || [];
        $('#tr-count').textContent = (body.total == null ? state.traffic.length : body.total) + ' captured';
        renderTraffic();
        if (!quiet && result.ok) toast('Traffic refreshed');
    }

    function renderTraffic() {
        const list = $('#tr-list');
        const filter = ($('#tr-filter').value || '').trim().toLowerCase();
        const entries = state.traffic.filter(entry => {
            if (!filter) return true;
            const haystack = [entry.from, entry.to, entry.method, entry.path, entry.status,
                entry.requestBody, entry.responseBody].join(' ').toLowerCase();
            return haystack.indexOf(filter) >= 0;
        });
        if (!entries.length) {
            list.innerHTML = '<div class="empty">No traffic captured yet.</div>';
            return;
        }
        list.innerHTML = entries.map(entry => {
            const statusClass = 's' + String(entry.status || 0).charAt(0);
            const expanded = state.trafficExpanded.has(entry.id);
            const body = expanded ? trafficBody(entry) : '';
            const from = entry.from || 'Unknown caller';
            const to = entry.to || 'Backend';
            return '<div class="traffic-row">' +
                '<div class="traffic-summary" data-traffic-id="' + entry.id + '">' +
                '<span class="method">' + esc(entry.method) + '</span>' +
                '<span class="route" title="' + esc(from + ' → ' + to) + '"><b>' + esc(from) + '</b>' +
                '<span class="arrow">→</span><b>' + esc(to) + '</b></span>' +
                '<span class="path" title="' + esc(entry.path + (entry.query ? '?' + entry.query : '')) + '">' +
                esc(entry.path) + (entry.query ? '<span class="muted">?' + esc(entry.query) + '</span>' : '') + '</span>' +
                '<span class="status ' + statusClass + '">' + esc(entry.status || 'ERR') + '</span>' +
                '<span class="ms">' + esc(entry.durationMs) + ' ms</span>' +
                '<span class="time">' + esc(entry.time) + '</span>' +
                '</div>' + body + '</div>';
        }).join('');

        $$('[data-traffic-id]', list).forEach(row => {
            row.addEventListener('click', function () {
                const id = Number(this.dataset.trafficId);
                if (state.trafficExpanded.has(id)) state.trafficExpanded.delete(id);
                else state.trafficExpanded.add(id);
                renderTraffic();
            });
        });
    }

    function trafficBody(entry) {
        const route = (entry.from || 'Unknown caller') + ' → ' + (entry.to || 'Backend');
        return '<div class="traffic-body">' +
            '<div class="tiny muted"><strong>' + esc(route) + '</strong> · ' + esc(entry.method) + ' ' +
            esc(entry.path) + (entry.query ? '?' + esc(entry.query) : '') + ' · ' + esc(entry.time) + '</div>' +
            '<div class="grid cols-2">' +
            '<div><div class="label">Request body</div><pre class="code-block light">' + esc(pretty(entry.requestBody)) + '</pre></div>' +
            '<div><div class="label">Response body</div><pre class="code-block light">' + esc(pretty(entry.responseBody)) + '</pre></div>' +
            '</div>' +
            '<div class="tiny muted">Client-Id: <span class="mono">' + esc(entry.clientId || '—') + '</span> · Request-Time: ' +
            '<span class="mono">' + esc(entry.requestTime || '—') + '</span> · Signature: <span class="mono">' +
            esc(entry.signature || '—') + '</span></div>' +
            '</div>';
    }

    async function clearTraffic() {
        if (!confirm('Clear captured traffic?')) return;
        await api('/api/portal/traffic', { method: 'DELETE' });
        state.trafficExpanded.clear();
        state.traffic = [];
        renderTraffic();
        $('#tr-count').textContent = '0 captured';
        toast('Traffic cleared', 'success');
    }

    // ----------------------------------------------------------------- logs

    function wireLogs() {
        $('#log-file').addEventListener('change', function () { loadLogs(); });
        $('#log-refresh').addEventListener('click', function () { openLogs(true); });
        $('#log-copy').addEventListener('click', function () { copy(state.logs, 'Log'); });
        $('#log-lines').addEventListener('change', function () { loadLogs(); });
        $('#log-level').addEventListener('change', renderLogs);
        $('#log-filter').addEventListener('input', renderLogs);
        $('#log-auto').addEventListener('change', startLogPolling);
    }

    function startLogPolling() {
        if (state.logTimer) clearInterval(state.logTimer);
        state.logTimer = setInterval(function () {
            if (state.view === 'logs' && $('#log-auto').checked) loadLogs(true);
        }, 3000);
    }

    function logFileQuery() {
        const select = $('#log-file');
        return select && select.value ? '&file=' + encodeURIComponent(select.value) : '';
    }

    /** Refresh the weekly file list, then read the selected file. */
    async function openLogs(notify) {
        await loadLogFiles();
        await loadLogs(notify);
    }

    async function loadLogFiles() {
        const result = await api('/api/portal/logs/files', { quiet: true });
        const select = $('#log-file');
        if (!select) return;
        const body = result.ok && result.body && typeof result.body === 'object' ? result.body : {};
        const files = Array.isArray(body.files) ? body.files : [];
        const previous = select.value;
        select.innerHTML = files.map(function (file) {
            const label = file.active ? file.name + ' · current week' : file.name;
            return '<option value="' + esc(file.name) + '">' + esc(label) + '</option>';
        }).join('') || '<option value="">goldpay.log (not created yet)</option>';
        const names = files.map(function (file) { return file.name; });
        const fallback = body.active || (files[0] && files[0].name) || '';
        select.value = previous && names.indexOf(previous) >= 0 ? previous : fallback;
    }

    async function loadLogs(quiet) {
        const lines = $('#log-lines').value || '500';
        const request = '/api/portal/logs?lines=' + encodeURIComponent(lines) + logFileQuery();
        let result = await api(request, { quiet: true });
        if (!result.ok && result.status === 404) {
            // The selected week may have aged out of retention; fall back to the active file.
            await loadLogFiles();
            result = await api('/api/portal/logs?lines=' + encodeURIComponent(lines) + logFileQuery(), { quiet: true });
        }
        if (!result.ok) {
            state.logs = '';
            const view = $('#log-view');
            view.textContent = result.raw || 'Log unavailable.';
            $('#log-count').textContent = result.status ? 'HTTP ' + result.status : 'unavailable';
            if (!quiet) toast('Cannot read the log file', 'error');
            return;
        }
        state.logs = result.raw || '';
        renderLogs();
        if (!quiet) toast('Log refreshed');
    }

    function renderLogs() {
        const level = ($('#log-level').value || '').toUpperCase();
        const filter = ($('#log-filter').value || '').trim().toLowerCase();
        const all = state.logs ? state.logs.split('\n') : [];
        const levelPattern = level ? new RegExp('\\s' + level + '\\s') : null;
        const lines = all.filter(function (line) {
            if (!line) return false;
            if (levelPattern && !levelPattern.test(line)) return false;
            if (filter && line.toLowerCase().indexOf(filter) < 0) return false;
            return true;
        });

        const view = $('#log-view');
        if (!lines.length) {
            view.innerHTML = '<span class="lv-debug">' +
                esc(state.logs ? 'No log lines match the current filters.' : 'The log file is empty or has not been written yet.') +
                '</span>';
        } else {
            view.innerHTML = lines.map(function (line) {
                const tone = /\sERROR\s/.test(line) ? 'lv-error'
                    : /\sWARN\s/.test(line) ? 'lv-warn'
                    : /\sDEBUG\s/.test(line) ? 'lv-debug' : '';
                return tone ? '<span class="' + tone + '">' + esc(line) + '</span>' : esc(line);
            }).join('\n');
            if ($('#log-auto').checked) {
                view.scrollTop = view.scrollHeight;
            }
        }
        $('#log-count').textContent = lines.length + ' / ' + all.length + ' lines';
    }

    // ------------------------------------------------------------- settings

    function wireSettings() {
        $('#settings-save').addEventListener('click', saveSettings);
        $('#settings-reload').addEventListener('click', loadSettings);
    }

    async function loadSettings() {
        const result = await api('/api/portal/settings', { quiet: true });
        if (!result.ok || !result.body) {
            $('#settings-state').textContent = 'unavailable';
            $('#settings-state').className = 'pill failed';
            return;
        }
        const settings = result.body;
        state.settings = settings;
        $('#set-mode').value = settings.mode || 'PULL';
        $('#set-amount-enabled').checked = !!settings.amountOverrideEnabled;
        $('#set-amount-value').value = settings.amountOverrideValue || '';
        $('#set-amount-currency').value = settings.amountOverrideCurrency || '';
        $('#set-force-enabled').checked = !!settings.forceResultEnabled;
        $('#set-force-code').value = settings.forceResultCode || '';
        $('#set-force-message').value = settings.forceResultMessage || '';
        $('#set-fail-next').value = settings.failNextPayments == null ? 0 : settings.failNextPayments;
        $('#set-notify-enabled').checked = settings.notifyEnabled !== false;
        $('#set-notify-delay').value = settings.notifyDelayMs == null ? 3000 : settings.notifyDelayMs;
        $('#settings-file').textContent = settings.file || '—';
        $('#settings-state').textContent = 'loaded';
        $('#settings-state').className = 'pill success';
        renderScenario(settings);
        if (state.overview) {
            $('#ov-settings-file').textContent = settings.file || '—';
            $('#side-mode').textContent = settings.mode || '—';
        }
    }

    async function saveSettings() {
        const payload = {
            mode: $('#set-mode').value,
            amountOverrideEnabled: $('#set-amount-enabled').checked,
            amountOverrideValue: $('#set-amount-value').value.trim(),
            amountOverrideCurrency: $('#set-amount-currency').value.trim(),
            forceResultEnabled: $('#set-force-enabled').checked,
            forceResultCode: $('#set-force-code').value.trim(),
            forceResultMessage: $('#set-force-message').value.trim(),
            failNextPayments: parseInt($('#set-fail-next').value || '0', 10),
            notifyEnabled: $('#set-notify-enabled').checked,
            notifyDelayMs: parseInt($('#set-notify-delay').value || '0', 10)
        };
        if (isNaN(payload.failNextPayments) || payload.failNextPayments < 0) {
            toast('fail next must be 0 or more', 'error');
            return;
        }
        if (isNaN(payload.notifyDelayMs) || payload.notifyDelayMs < 0) {
            toast('notify delay must be 0 or more', 'error');
            return;
        }
        const button = $('#settings-save');
        button.disabled = true;
        button.textContent = 'Saving…';
        const result = await api('/api/portal/settings', { method: 'PUT', body: payload });
        button.disabled = false;
        button.textContent = 'Save settings';
        if (!result.ok) return;
        state.settings = result.body;
        toast('Settings saved', 'success');
        await loadSettings();
        loadOverview(true);
    }

    // ----------------------------------------------------------------- init

    document.addEventListener('DOMContentLoaded', function () {
        wireLogin();
        const user = currentUser();
        if (user) {
            $('#login-screen').classList.add('hidden');
            $('#app').classList.remove('hidden');
            boot();
        }
    });
})();
