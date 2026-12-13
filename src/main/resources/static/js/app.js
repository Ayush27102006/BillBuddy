/* ==========================================================================
   BillBuddy — shared frontend runtime
   Plain ES2020, no framework, no build step. Every function here talks to the
   real Spring Boot API; nothing is mocked and no data is stored in localStorage
   except the theme preference (a UI setting, not business data).
   ========================================================================== */
(function () {
  'use strict';

  const BB = window.BB = {};

  /* ------------------------------------------------------------------ */
  /* Formatting                                                          */
  /* ------------------------------------------------------------------ */

  const inr = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

  BB.money = function (value) {
    const n = Number(value || 0);
    return '₹' + inr.format(n);
  };

  BB.number = function (value) {
    return inr.format(Number(value || 0));
  };

  BB.compact = function (value) {
    const n = Number(value || 0);
    const abs = Math.abs(n);
    if (abs >= 10000000) return '₹' + (n / 10000000).toFixed(2) + ' Cr';
    if (abs >= 100000) return '₹' + (n / 100000).toFixed(2) + ' L';
    if (abs >= 1000) return '₹' + (n / 1000).toFixed(1) + 'K';
    return BB.money(n);
  };

  BB.date = function (iso) {
    if (!iso) return '—';
    const d = new Date(iso + (String(iso).length === 10 ? 'T00:00:00' : ''));
    if (Number.isNaN(d.getTime())) return iso;
    return d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
  };

  BB.dateTime = function (iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return iso;
    return d.toLocaleString('en-IN', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  };

  BB.today = function () {
    const d = new Date();
    const off = d.getTimezoneOffset();
    return new Date(d.getTime() - off * 60000).toISOString().slice(0, 10);
  };

  BB.monthStart = function () {
    const d = new Date();
    return new Date(d.getFullYear(), d.getMonth(), 1).toISOString().slice(0, 10);
  };

  BB.escape = function (value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  };

  BB.initials = function (name) {
    if (!name) return '?';
    const parts = String(name).trim().split(/\s+/);
    return ((parts[0] || '')[0] || '' ).concat(parts.length > 1 ? (parts[parts.length - 1][0] || '') : '').toUpperCase() || '?';
  };

  const AVATAR_COLORS = ['#7C5CFC', '#22C55E', '#F59E0B', '#38BDF8', '#F87171', '#A78BFA', '#14B8A6', '#EC4899'];
  BB.avatarColor = function (seed) {
    const s = String(seed || '');
    let hash = 0;
    for (let i = 0; i < s.length; i++) hash = (hash * 31 + s.charCodeAt(i)) >>> 0;
    return AVATAR_COLORS[hash % AVATAR_COLORS.length];
  };

  BB.statusClass = function (status) {
    const s = String(status || '').toUpperCase();
    if (s === 'PARTIALLY_PAID') return 'badge-partial';
    if (s === 'PAID') return 'badge-paid';
    if (s === 'OVERDUE' || s === 'CANCELLED') return 'badge-overdue';
    if (s === 'DRAFT') return 'badge-draft';
    if (s === 'PAUSED') return 'badge-paused';
    if (s === 'ACTIVE') return 'badge-active';
    if (s === 'INCOME') return 'badge-income';
    if (s === 'EXPENSE') return 'badge-expense';
    return 'badge-unpaid';
  };

  BB.statusLabel = function (status) {
    const s = String(status || '').toUpperCase();
    if (s === 'PARTIALLY_PAID') return 'Partially paid';
    return s.charAt(0) + s.slice(1).toLowerCase();
  };

  /* ------------------------------------------------------------------ */
  /* API client                                                          */
  /* ------------------------------------------------------------------ */

  class ApiError extends Error {
    constructor(message, status) {
      super(message);
      this.status = status;
    }
  }
  BB.ApiError = ApiError;

  BB.api = async function (path, options = {}) {
    const config = {
      method: options.method || 'GET',
      headers: { Accept: 'application/json' },
      credentials: 'same-origin'
    };
    if (options.body !== undefined) {
      config.headers['Content-Type'] = 'application/json';
      config.body = JSON.stringify(options.body);
    }

    let response;
    try {
      if (!['GET', 'HEAD', 'OPTIONS'].includes(config.method.toUpperCase())) {
        const csrf = await fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' });
        if (!csrf.ok) throw new Error('Session setup failed');
        const token = await csrf.json();
        config.headers[token.header] = token.value;
      }
      response = await fetch('/api' + path, config);
    } catch (err) {
      throw new ApiError('Cannot reach the server. Is BillBuddy running?', 0);
    }

    if (response.status === 401) {
      window.location.href = '/login.html?next=' + encodeURIComponent(location.pathname + location.search);
      throw new ApiError('Please sign in to continue.', 401);
    }

    const isJson = (response.headers.get('content-type') || '').includes('application/json');
    const payload = isJson ? await response.json() : null;

    if (!response.ok) {
      const message = (payload && payload.message) || 'Request failed (' + response.status + ').';
      throw new ApiError(message, response.status);
    }
    if (payload && typeof payload === 'object' && 'success' in payload) {
      return payload.data !== undefined ? payload.data : payload;
    }
    return payload;
  };

  /* ------------------------------------------------------------------ */
  /* Toasts                                                              */
  /* ------------------------------------------------------------------ */

  function toastStack() {
    let stack = document.querySelector('.toast-stack');
    if (!stack) {
      stack = document.createElement('div');
      stack.className = 'toast-stack';
      document.body.appendChild(stack);
    }
    return stack;
  }

  const TOAST_ICON = {
    success: 'check-circle-2',
    error: 'alert-circle',
    warning: 'alert-triangle',
    info: 'info'
  };

  BB.toast = function (message, type = 'success', timeout = 3800) {
    const stack = toastStack();
    const el = document.createElement('div');
    el.className = 'toast ' + type;
    el.innerHTML = '<i data-lucide="' + (TOAST_ICON[type] || 'info') + '"></i><div>' + BB.escape(message) + '</div>';
    stack.appendChild(el);
    BB.icons(el);
    setTimeout(() => {
      el.style.transition = 'opacity .2s ease, transform .2s ease';
      el.style.opacity = '0';
      el.style.transform = 'translateX(12px)';
      setTimeout(() => el.remove(), 220);
    }, timeout);
  };

  /* ------------------------------------------------------------------ */
  /* Modal                                                               */
  /* ------------------------------------------------------------------ */

  /**
   * Opens a modal. The body may be a DOM node or an HTML string.
   * Returns { close, root } so callers can wire their own handlers.
   */
  BB.modal = function ({ title, subtitle, body, size = '', footer = null, onClose = null }) {
    const overlay = document.createElement('div');
    overlay.className = 'overlay';
    overlay.innerHTML =
      '<div class="modal ' + size + '" role="dialog" aria-modal="true">' +
        '<div class="modal-head">' +
          '<div><div class="modal-title">' + BB.escape(title || '') + '</div>' +
          (subtitle ? '<div class="modal-sub">' + BB.escape(subtitle) + '</div>' : '') + '</div>' +
          '<button class="modal-close" data-close aria-label="Close"><i data-lucide="x"></i></button>' +
        '</div>' +
        '<div class="modal-body"></div>' +
        (footer === false ? '' : '<div class="modal-foot"></div>') +
      '</div>';

    const modalBody = overlay.querySelector('.modal-body');
    if (typeof body === 'string') modalBody.innerHTML = body;
    else if (body) modalBody.appendChild(body);

    const foot = overlay.querySelector('.modal-foot');
    if (footer && foot) {
      if (typeof footer === 'string') foot.innerHTML = footer;
      else foot.appendChild(footer);
    }

    function close() {
      overlay.remove();
      document.removeEventListener('keydown', onKey);
      if (onClose) onClose();
    }
    function onKey(e) {
      if (e.key === 'Escape') close();
    }

    overlay.addEventListener('mousedown', (e) => { if (e.target === overlay) close(); });
    overlay.querySelectorAll('[data-close]').forEach((btn) => btn.addEventListener('click', close));
    document.addEventListener('keydown', onKey);

    document.body.appendChild(overlay);
    BB.icons(overlay);
    return { root: overlay, body: modalBody, footer: foot, close };
  };

  BB.confirm = function ({ title = 'Are you sure?', message = '', confirmLabel = 'Confirm', danger = true }) {
    return new Promise((resolve) => {
      let settled = false;
      const modal = BB.modal({
        title,
        body: '<p class="muted" style="margin:0">' + BB.escape(message) + '</p>',
        onClose: () => { if (!settled) resolve(false); }
      });
      const footer = document.createElement('div');
      footer.className = 'flex gap-10';
      footer.innerHTML =
        '<button class="btn" data-cancel>Cancel</button>' +
        '<button class="btn ' + (danger ? 'btn-danger' : 'btn-primary') + '" data-ok>' + BB.escape(confirmLabel) + '</button>';
      modal.root.querySelector('.modal-foot').appendChild(footer);
      footer.querySelector('[data-cancel]').onclick = () => { settled = true; resolve(false); modal.close(); };
      footer.querySelector('[data-ok]').onclick = () => { settled = true; resolve(true); modal.close(); };
    });
  };

  /* ------------------------------------------------------------------ */
  /* Icons                                                               */
  /* ------------------------------------------------------------------ */

  BB.icons = function (root) {
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons({ nameAttr: 'data-lucide', attrs: { 'aria-hidden': 'true' } });
    }
  };

  /* ------------------------------------------------------------------ */
  /* Theme                                                               */
  /* ------------------------------------------------------------------ */

  /** Resolve a preference of dark | light | system to the actual theme. */
  BB.resolveTheme = function (theme) {
    const pref = theme === 'light' || theme === 'system' ? theme : 'dark';
    if (pref !== 'system') return pref;
    try {
      return window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches
        ? 'light' : 'dark';
    } catch (e) {
      return 'dark';
    }
  };

  BB.applyTheme = function (theme) {
    const pref = theme === 'light' || theme === 'system' ? theme : 'dark';
    const value = BB.resolveTheme(pref);
    document.documentElement.setAttribute('data-theme', value);
    document.documentElement.setAttribute('data-theme-pref', pref);
    try { localStorage.setItem('bb_theme', pref); } catch (e) { /* private mode */ }
    const icon = document.querySelector('[data-theme-icon]');
    if (icon) icon.setAttribute('data-lucide', value === 'light' ? 'moon' : 'sun');
    BB.icons();
  };

  /** The saved preference: dark, light or system. */
  BB.currentTheme = function () {
    try { return localStorage.getItem('bb_theme') || 'dark'; } catch (e) { return 'dark'; }
  };

  /** The theme actually on screen once "system" has been resolved. */
  BB.resolvedTheme = function () {
    return document.documentElement.getAttribute('data-theme') === 'light' ? 'light' : 'dark';
  };

  // Apply immediately to avoid a flash of the wrong theme.
  BB.applyTheme(BB.currentTheme());

  /* ------------------------------------------------------------------ */
  /* App shell                                                           */
  /* ------------------------------------------------------------------ */

  const NAV = [
    { label: 'Overview', items: [
      { key: 'dashboard', href: '/dashboard.html', icon: 'layout-dashboard', text: 'Dashboard' },
      { key: 'customers', href: '/customers.html', icon: 'users', text: 'Customers' },
      { key: 'income', href: '/income.html', icon: 'trending-up', text: 'Income' },
      { key: 'expenses', href: '/expenses.html', icon: 'trending-down', text: 'Expenses' },
      { key: 'categories', href: '/categories.html', icon: 'tags', text: 'Categories' }
    ]},
    { label: 'Billing', items: [
      { key: 'invoices', href: '/invoices.html', icon: 'file-text', text: 'Invoices' },
      { key: 'payments', href: '/payments.html', icon: 'credit-card', text: 'Payments' },
      { key: 'recurring-bills', href: '/recurring-bills.html', icon: 'repeat', text: 'Recurring Bills' },
      { key: 'reminders', href: '/reminders.html', icon: 'bell', text: 'Reminders' }
    ]},
    { label: 'Insights', items: [
      { key: 'reports', href: '/reports.html', icon: 'bar-chart-3', text: 'Financial Reports' },
      { key: 'transactions', href: '/transactions.html', icon: 'history', text: 'Transaction History' }
    ]},
    { label: 'Account', items: [
      { key: 'profile', href: '/profile.html', icon: 'user-round', text: 'Profile', plain: true },
      { key: 'settings', href: '/settings.html', icon: 'settings', text: 'Settings', plain: true },
      { key: 'logout', href: '#logout', icon: 'log-out', text: 'Logout', plain: true }
    ]}
  ];

  const LOGO_SVG =
    '<svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">' +
      '<path d="M6.5 3.5h9.2L19 6.8v13.7l-2.6-1.5-2.5 1.5-2.5-1.5-2.5 1.5-2.4-1.4V3.5Z" stroke="#fff" stroke-width="1.6" stroke-linejoin="round"/>' +
      '<path d="M9 8.6h5.4M9 12h5.4M9 15.4h3.2" stroke="#fff" stroke-width="1.6" stroke-linecap="round"/>' +
    '</svg>';

  /**
   * Renders the sidebar, top bar and page header into the page.
   * Every page calls BB.shell({ active, title, subtitle, actions }).
   */
  BB.shell = async function ({ active, title, subtitle, actions = '', search = true, dateRange = false }) {
    // 1. Guard: an unauthenticated visitor is sent to the login page.
    let session = null;
    try {
      session = await fetch('/api/auth/status', { credentials: 'same-origin' }).then((r) => r.json());
    } catch (e) {
      window.location.href = '/login.html';
      return null;
    }
    if (!session || !session.authenticated) {
      window.location.href = '/login.html?next=' + encodeURIComponent(location.pathname + location.search);
      return null;
    }
    BB.user = session.user;

    const navHtml = NAV.map((group) => {
      const items = group.items.map((item) => {
        if (item.key === 'logout') {
          return '<a class="nav-item" href="#logout" data-logout><i data-lucide="' + item.icon + '"></i><span>' + item.text + '</span></a>';
        }
        return '<a class="nav-item' + (active === item.key ? ' active' : '') + '" href="' + item.href + '">' +
          '<i data-lucide="' + item.icon + '"></i><span>' + item.text + '</span>' +
          (item.badge ? '<span class="nav-badge" data-nav-badge>' + item.badge + '</span>' : '') +
        '</a>';
      }).join('');
      return '<div class="nav-label">' + group.label + '</div>' + items;
    }).join('');

    const sidebar = document.createElement('aside');
    sidebar.className = 'sidebar';
    sidebar.id = 'sidebar';
    sidebar.innerHTML =
      '<a class="brand" href="/dashboard.html">' +
        '<span class="brand-mark">' + LOGO_SVG + '</span>' +
        '<span><span class="brand-name">BillBuddy</span><span class="brand-tag">Your finances, simplified.</span></span>' +
      '</a>' +
      '<nav class="nav">' + navHtml + '</nav>' +
      '<div class="sidebar-foot">' +
        '<div class="usage-card">' +
          '<div class="flex-between"><span class="usage-title">Workspace</span><i data-lucide="sparkles" style="width:14px;height:14px;color:var(--primary-2)"></i></div>' +
          '<div class="usage-sub" data-workspace-line>Loading…</div>' +
          '<div class="usage-bar"><span style="width:72%"></span></div>' +
        '</div>' +
      '</div>';

    const topbar = document.createElement('header');
    topbar.className = 'topbar';
    topbar.innerHTML =
      '<button class="icon-btn no-print" data-menu-toggle style="display:none" aria-label="Menu"><i data-lucide="menu"></i></button>' +
      '<div><div class="page-title">' + BB.escape(title) + '</div>' +
        (subtitle ? '<div class="page-sub">' + BB.escape(subtitle) + '</div>' : '') + '</div>' +
      '<div class="topbar-spacer"></div>' +
      (dateRange ? '<div class="pill-group no-print" data-range-group>' +
        '<button class="pill active" data-range="this_month">This month</button>' +
        '<button class="pill" data-range="last_30_days">30 days</button>' +
        '<button class="pill" data-range="this_quarter">Quarter</button>' +
        '<button class="pill" data-range="this_year">Year</button>' +
      '</div>' : '') +
      (search ? '<div class="search-box no-print"><i data-lucide="search"></i>' +
        '<input type="search" placeholder="Search…" data-global-search aria-label="Search">' +
        '<kbd>↵</kbd></div>' : '') +
      '<div class="no-print" style="display:flex;align-items:center;gap:8px">' +
        actions +
        '<button class="icon-btn" data-notifications aria-label="Notifications"><i data-lucide="bell"></i><span class="dot hidden" data-notif-dot></span></button>' +
        '<button class="icon-btn" data-theme-toggle aria-label="Toggle theme"><i data-lucide="sun" data-theme-icon></i></button>' +
        '<div style="position:relative">' +
          '<button class="icon-btn" data-profile-toggle aria-label="Account" style="padding:0;overflow:hidden">' +
            '<span class="avatar sm" style="border-radius:10px;width:100%;height:100%;display:grid;place-items:center;background:' +
              BB.avatarColor(BB.user.name || BB.user.username) + '">' + BB.initials(BB.user.name || BB.user.username) + '</span>' +
          '</button>' +
        '</div>' +
      '</div>';

    const main = document.querySelector('main.main') || document.querySelector('main');
    document.body.insertBefore(sidebar, document.body.firstChild);
    if (main) {
      main.insertBefore(topbar, main.firstChild);
    } else {
      document.body.insertBefore(topbar, document.body.firstChild);
    }

    const shellEl = document.createElement('div');
    shellEl.className = 'layout';
    // Move sidebar + main into the layout wrapper.
    document.body.insertBefore(shellEl, document.body.firstChild);
    shellEl.appendChild(sidebar);
    shellEl.appendChild(main);

    BB.icons();

    // ---- Responsive menu -------------------------------------------
    const menuBtn = topbar.querySelector('[data-menu-toggle]');
    if (window.matchMedia('(max-width: 980px)').matches) {
      menuBtn.style.display = 'grid';
    }
    window.addEventListener('resize', () => {
      menuBtn.style.display = window.matchMedia('(max-width: 980px)').matches ? 'grid' : 'none';
    });
    menuBtn.addEventListener('click', () => sidebar.classList.toggle('open'));
    document.addEventListener('click', (e) => {
      if (!sidebar.contains(e.target) && !menuBtn.contains(e.target)) sidebar.classList.remove('open');
    });

    // ---- Theme toggle ---------------------------------------------
    topbar.querySelector('[data-theme-toggle]').addEventListener('click', () => {
      const next = BB.currentTheme() === 'light' ? 'dark' : 'light';
      BB.applyTheme(next);
      BB.api('/profile/theme', { method: 'PUT', body: { theme: next } }).catch(() => {});
    });
    if (BB.user.theme) BB.applyTheme(BB.user.theme);

    // ---- Logout ---------------------------------------------------
    document.querySelectorAll('[data-logout]').forEach((el) => {
      el.addEventListener('click', async (e) => {
        e.preventDefault();
        try { await BB.api('/auth/logout', { method: 'POST' }); } catch (err) { /* ignore */ }
        window.location.href = '/login.html';
      });
    });

    // ---- Profile dropdown ----------------------------------------
    const profileToggle = topbar.querySelector('[data-profile-toggle]');
    profileToggle.addEventListener('click', (e) => {
      e.stopPropagation();
      closeAllDropdowns();
      const dd = document.createElement('div');
      dd.className = 'dropdown';
      dd.style.top = '52px';
      dd.innerHTML =
        '<div style="padding:10px 10px 8px"><div style="font-size:13px;font-weight:600">' + BB.escape(BB.user.name || BB.user.username) + '</div>' +
        '<div style="font-size:11.5px;color:var(--text-3)">' + BB.escape(BB.user.email || '') + '</div></div>' +
        '<div class="dropdown-sep"></div>' +
        '<a class="dropdown-item" href="/profile.html"><i data-lucide="user-round"></i>My profile</a>' +
        '<a class="dropdown-item" href="/settings.html"><i data-lucide="settings"></i>Settings</a>' +
        '<a class="dropdown-item" href="/reminders.html"><i data-lucide="bell"></i>Notifications</a>' +
        '<div class="dropdown-sep"></div>' +
        '<div class="dropdown-item" data-logout><i data-lucide="log-out"></i>Sign out</div>';
      dd.querySelectorAll('[data-logout]').forEach((el) => el.addEventListener('click', async () => {
        try { await BB.api('/auth/logout', { method: 'POST' }); } catch (err) { /* ignore */ }
        window.location.href = '/login.html';
      }));
      profileToggle.parentElement.appendChild(dd);
      BB.icons(dd);
    });

    // ---- Notifications -------------------------------------------
    topbar.querySelector('[data-notifications]').addEventListener('click', async (e) => {
      e.stopPropagation();
      closeAllDropdowns();
      const dd = document.createElement('div');
      dd.className = 'dropdown notif-panel';
      dd.style.top = '52px';
      dd.innerHTML = '<div class="dropdown-head">Notifications</div><div style="padding:12px" class="muted tiny">Loading…</div>';
      topbar.lastElementChild.appendChild(dd);
      try {
        const data = await BB.api('/reminders?limit=8');
        const rows = (data.reminders || []).map((r) =>
          '<div class="notif-row ' + (r.read ? '' : 'unread') + '" data-link="' + BB.escape(r.link || '/reminders.html') + '" data-id="' + r.reminderId + '">' +
            '<div class="notif-icon"><i data-lucide="' + (r.read ? 'bell' : 'bell-ring') + '"></i></div>' +
            '<div class="grow"><div class="notif-title">' + BB.escape(r.title || 'Reminder') + '</div>' +
            '<div class="notif-msg">' + BB.escape(r.message || '') + '</div>' +
            '<div class="notif-msg">' + BB.escape(r.prettyDate || '') + '</div></div>' +
          '</div>').join('');
        dd.innerHTML = '<div class="dropdown-head">Notifications' +
          (data.unread ? ' · ' + data.unread + ' unread' : '') + '</div>' +
          (rows || '<div style="padding:16px" class="muted tiny">You are all caught up.</div>') +
          '<div class="dropdown-sep"></div><a class="dropdown-item" href="/reminders.html"><i data-lucide="arrow-right"></i>Open notification centre</a>';
        dd.querySelectorAll('[data-link]').forEach((row) => row.addEventListener('click', async () => {
          try { await BB.api('/reminders/' + row.dataset.id + '/read', { method: 'POST' }); } catch (err) { /* ignore */ }
          window.location.href = row.dataset.link;
        }));
        BB.icons(dd);
      } catch (err) {
        dd.innerHTML = '<div style="padding:16px" class="muted tiny">' + BB.escape(err.message) + '</div>';
      }
    });

    // ---- Global search -------------------------------------------
    const searchInput = topbar.querySelector('[data-global-search]');
    if (searchInput) {
      searchInput.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          const q = searchInput.value.trim();
          if (q) window.location.href = '/transactions.html?q=' + encodeURIComponent(q);
        }
      });
      document.addEventListener('keydown', (e) => {
        if (e.key === '/' && document.activeElement !== searchInput) {
          e.preventDefault();
          searchInput.focus();
        }
      });
    }

    // ---- Workspace line -------------------------------------------
    try {
      const dash = await BB.api('/dashboard?range=this_month');
      const line = sidebar.querySelector('[data-workspace-line]');
      if (line) line.textContent = dash.kpis.customers + ' customers · ' + dash.kpis.invoices + ' invoices';
    } catch (err) {
      const line = sidebar.querySelector('[data-workspace-line]');
      if (line) line.textContent = 'Ready';
    }

    // ---- Unread badge --------------------------------------------
    try {
      const reminders = await BB.api('/reminders?limit=1');
      const dot = topbar.querySelector('[data-notif-dot]');
      if (dot && reminders.unread > 0) dot.classList.remove('hidden');
    } catch (err) { /* ignore */ }

    BB.icons();
    return { sidebar, topbar };
  };

  function closeAllDropdowns() {
    document.querySelectorAll('.dropdown').forEach((d) => d.remove());
  }
  document.addEventListener('click', closeAllDropdowns);

  /* ------------------------------------------------------------------ */
  /* Small helpers used by multiple pages                                */
  /* ------------------------------------------------------------------ */

  BB.qs = function (name) {
    return new URLSearchParams(location.search).get(name);
  };

  BB.emptyRow = function (colspan, title, sub) {
    return '<tr><td colspan="' + colspan + '"><div class="empty-state">' +
      '<div class="empty-icon"><i data-lucide="inbox"></i></div>' +
      '<div class="empty-title">' + BB.escape(title) + '</div>' +
      '<div class="empty-sub">' + BB.escape(sub || '') + '</div></div></td></tr>';
  };

  BB.skeletonRows = function (colspan, rows = 5) {
    let html = '';
    for (let i = 0; i < rows; i++) {
      html += '<tr><td colspan="' + colspan + '"><div class="skeleton" style="height:18px;margin:6px 0"></div></td></tr>';
    }
    return html;
  };

  /** Downloads a CSV already returned by the API as an authenticated blob. */
  BB.download = async function (path, fallbackName) {
    const res = await fetch('/api' + path, { credentials: 'same-origin' });
    if (res.status === 401) { window.location.href = '/login.html'; return; }
    if (!res.ok) throw new ApiError('Export failed (' + res.status + ').', res.status);
    const blob = await res.blob();
    const disposition = res.headers.get('content-disposition') || '';
    const match = /filename="?([^"]+)"?/.exec(disposition);
    const name = match ? match[1] : fallbackName;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = name;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
    BB.toast('Download started: ' + name, 'success');
  };

  /** Chart.js defaults tuned for the dark UI. */
  BB.chartDefaults = function () {
    if (!window.Chart) return;
    const styles = getComputedStyle(document.documentElement);
    const text2 = styles.getPropertyValue('--text-2').trim() || '#94A3B8';
    const border = styles.getPropertyValue('--border-soft').trim() || '#1C2430';
    const font = styles.getPropertyValue('--font').trim() || 'Inter, sans-serif';
    Chart.defaults.font.family = font;
    Chart.defaults.font.size = 11;
    Chart.defaults.color = text2;
    Chart.defaults.borderColor = border;
    Chart.defaults.plugins.legend.display = false;
    Chart.defaults.plugins.tooltip.backgroundColor = '#0F151D';
    Chart.defaults.plugins.tooltip.borderColor = border;
    Chart.defaults.plugins.tooltip.borderWidth = 1;
    Chart.defaults.plugins.tooltip.padding = 10;
    Chart.defaults.plugins.tooltip.cornerRadius = 8;
    Chart.defaults.plugins.tooltip.titleColor = '#F8FAFC';
    Chart.defaults.plugins.tooltip.bodyColor = '#CBD5E1';
    Chart.defaults.animation.duration = 550;
  };

  /** Builds a vertical gradient for area charts. */
  BB.gradient = function (ctx, hex, alphaTop) {
    const g = ctx.createLinearGradient(0, 0, 0, ctx.canvas.clientHeight || 260);
    g.addColorStop(0, hexToRgba(hex, alphaTop == null ? 0.32 : alphaTop));
    g.addColorStop(1, hexToRgba(hex, 0));
    return g;
  };

  function hexToRgba(hex, alpha) {
    const value = String(hex || '#7C5CFC').replace('#', '');
    const bigint = parseInt(value.length === 3 ? value.split('').map((c) => c + c).join('') : value, 16);
    const r = (bigint >> 16) & 255, g = (bigint >> 8) & 255, b = bigint & 255;
    return 'rgba(' + r + ',' + g + ',' + b + ',' + alpha + ')';
  }
  BB.hexToRgba = hexToRgba;

  /** Destroys a chart attached to a canvas id, then creates a new one. */
  const charts = {};
  BB.chart = function (canvasId, config) {
    const canvas = document.getElementById(canvasId);
    if (!canvas || !window.Chart) return null;
    if (charts[canvasId]) charts[canvasId].destroy();
    charts[canvasId] = new Chart(canvas.getContext('2d'), config);
    return charts[canvasId];
  };
  BB.destroyCharts = function () {
    Object.keys(charts).forEach((k) => { charts[k].destroy(); delete charts[k]; });
  };

  /** Formats a number for the chart axis. */
  BB.axisMoney = function (value) {
    const n = Number(value || 0);
    if (Math.abs(n) >= 10000000) return '₹' + (n / 10000000).toFixed(1) + 'Cr';
    if (Math.abs(n) >= 100000) return '₹' + (n / 100000).toFixed(1) + 'L';
    if (Math.abs(n) >= 1000) return '₹' + (n / 1000).toFixed(0) + 'K';
    return '₹' + n;
  };

  /* ------------------------------------------------------------------ */
  /* PDF documents (jsPDF, drawn on a canvas so ₹ renders correctly)     */
  /* ------------------------------------------------------------------ */

  /**
   * Renders a document to an offscreen canvas and embeds it in a jsPDF page.
   * Drawing on a canvas means the browser supplies the font, so the rupee sign
   * is correct (jsPDF's built-in fonts have no ₹ glyph).
   */
  BB.pdf = function ({ filename, width = 900, height = 1240, draw }) {
    if (!window.jspdf || !window.jspdf.jsPDF) {
      BB.toast('The PDF library is still loading. Try again in a moment.', 'warning');
      return;
    }
    const scale = 2;
    const canvas = document.createElement('canvas');
    canvas.width = width * scale;
    canvas.height = height * scale;
    const ctx = canvas.getContext('2d');
    ctx.scale(scale, scale);
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, width, height);
    draw(ctx, width, height);

    const { jsPDF } = window.jspdf;
    const pdf = new jsPDF({ unit: 'pt', format: 'a4', orientation: 'portrait' });
    const pageW = pdf.internal.pageSize.getWidth();
    const pageH = pdf.internal.pageSize.getHeight();
    const ratio = Math.min(pageW / width, pageH / height);
    pdf.addImage(canvas.toDataURL('image/jpeg', 0.95), 'JPEG', 0, 0, width * ratio, height * ratio);
    pdf.save(filename);
  };

  /** Common invoice/receipt drawing primitives. */
  BB.doc = {
    header(ctx, title, subtitle, meta) {
      ctx.fillStyle = '#0B0F14';
      ctx.fillRect(0, 0, 900, 132);
      ctx.fillStyle = '#7C5CFC';
      ctx.fillRect(0, 132, 900, 4);

      ctx.fillStyle = '#FFFFFF';
      ctx.font = '700 26px Inter, Segoe UI, sans-serif';
      ctx.fillText('BillBuddy', 56, 60);
      ctx.font = '400 12px Inter, Segoe UI, sans-serif';
      ctx.fillStyle = '#94A3B8';
      ctx.fillText('Your finances, simplified.', 56, 80);

      ctx.textAlign = 'right';
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '700 30px Inter, Segoe UI, sans-serif';
      ctx.fillText(title, 844, 62);
      ctx.font = '400 12px Inter, Segoe UI, sans-serif';
      ctx.fillStyle = '#94A3B8';
      ctx.fillText(subtitle || '', 844, 82);
      ctx.textAlign = 'left';

      let x = 56;
      if (meta) {
        ctx.font = '400 11px Inter, Segoe UI, sans-serif';
        meta.forEach((block) => {
          ctx.fillStyle = '#64748B';
          ctx.font = '600 10px Inter, Segoe UI, sans-serif';
          ctx.fillText(block.label.toUpperCase(), x, 112);
          ctx.fillStyle = '#E2E8F0';
          ctx.font = '500 11px Inter, Segoe UI, sans-serif';
          ctx.fillText(block.value, x, 126);
          x += 210;
        });
      }
    },

    sectionTitle(ctx, text, y) {
      ctx.fillStyle = '#0B1220';
      ctx.font = '700 13px Inter, Segoe UI, sans-serif';
      ctx.fillText(text, 56, y);
      ctx.fillStyle = '#E2E8F0';
      ctx.fillRect(56, y + 8, 788, 1);
    },

    row(ctx, y, cells, opts = {}) {
      const widths = opts.widths || [340, 120, 160, 168];
      let x = 56;
      ctx.font = (opts.bold ? '700 ' : '400 ') + (opts.size || 12) + 'px Inter, Segoe UI, sans-serif';
      ctx.fillStyle = opts.color || '#334155';
      cells.forEach((cell, i) => {
        const w = widths[i] || 120;
        if (i > 0) ctx.textAlign = 'right';
        const text = String(cell == null ? '' : cell);
        ctx.fillText(trimTo(ctx, text, w - 10), i > 0 ? x + w - 10 : x, y);
        ctx.textAlign = 'left';
        x += w;
      });
    },

    totalsRow(ctx, y, label, value, strong) {
      ctx.textAlign = 'right';
      ctx.font = (strong ? '700 15px' : '400 12px') + ' Inter, Segoe UI, sans-serif';
      ctx.fillStyle = strong ? '#0B1220' : '#475569';
      ctx.fillText(label, 640, y);
      ctx.font = (strong ? '700 15px' : '600 12px') + ' Inter, Segoe UI, sans-serif';
      ctx.fillStyle = strong ? '#111827' : '#0B1220';
      ctx.fillText(value, 844, y);
      ctx.textAlign = 'left';
    },

    footer(ctx, text) {
      ctx.fillStyle = '#94A3B8';
      ctx.font = '400 10px Inter, Segoe UI, sans-serif';
      ctx.fillText(text, 56, 1188);
      ctx.textAlign = 'right';
      ctx.fillText('Generated by BillBuddy on ' + new Date().toLocaleString('en-IN'), 844, 1188);
      ctx.textAlign = 'left';
    },

    badge(ctx, x, y, label, color) {
      ctx.font = '700 11px Inter, Segoe UI, sans-serif';
      const w = ctx.measureText(label).width + 22;
      ctx.fillStyle = color + '22';
      roundRect(ctx, x, y - 14, w, 22, 6);
      ctx.fill();
      ctx.fillStyle = color;
      ctx.fillText(label, x + 11, y + 1);
    }
  };

  function roundRect(ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function trimTo(ctx, text, maxWidth) {
    if (ctx.measureText(text).width <= maxWidth) return text;
    let value = text;
    while (value.length > 3 && ctx.measureText(value + '…').width > maxWidth) {
      value = value.slice(0, -1);
    }
    return value + '…';
  }

  BB.trimTo = trimTo;
  BB.roundRect = roundRect;
})();
