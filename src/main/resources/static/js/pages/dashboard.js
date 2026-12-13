/* Dashboard page controller */
(async function () {
  const shell = await BB.shell({
    active: 'dashboard',
    title: 'Dashboard',
    subtitle: 'Your finances at a glance',
    dateRange: true
  });
  if (!shell) return;

  const ICONS = {
    'Total Income': 'trending-up',
    'Total Expenses': 'trending-down',
    'Net Cash Flow': 'activity',
    'Outstanding': 'clock'
  };
  const TONES = {
    'Total Income': 'income',
    'Total Expenses': 'expense',
    'Net Cash Flow': 'primary',
    'Outstanding': 'warning'
  };

  let state = { range: 'this_month', data: null, attention: 'upcoming' };

  if (BB.user) {
    const hour = new Date().getHours();
    const part = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
    document.getElementById('greeting').textContent = part + ', ' + (BB.user.firstName || 'there');
    document.getElementById('greeting-sub').textContent =
      new Date().toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  }

  BB.chartDefaults();

  /* ------------------------------------------------------------------ */
  /* Load                                                               */
  /* ------------------------------------------------------------------ */

  async function load(range) {
    state.range = range;
    try {
      state.data = await BB.api('/dashboard?range=' + encodeURIComponent(range));
      render();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function render() {
    const d = state.data;
    if (!d) return;
    renderCards(d);
    renderKpis(d);
    renderCharts(d);
    renderCategoryAnalysis(d);
    renderRecentTransactions(d);
    renderAttention(d);
    renderRecentInvoices(d);
    document.getElementById('trend-sub').textContent =
      BB.date(d.from) + ' → ' + BB.date(d.to);
    BB.icons();
  }

  /* ------------------------------------------------------------------ */
  /* Summary cards                                                       */
  /* ------------------------------------------------------------------ */

  function renderCards(d) {
    const wrap = document.getElementById('summary-cards');
    wrap.innerHTML = d.cards.map((card) => {
      const tone = TONES[card.label] || 'primary';
      const icon = ICONS[card.label] || 'activity';
      let trendHtml = '<span class="muted tiny">vs previous period</span>';
      if (card.change !== undefined && card.change !== null) {
        const dir = card.direction === 'up' ? 'up' : card.direction === 'down' ? 'down' : 'flat';
        const arrow = dir === 'up' ? 'arrow-up-right' : dir === 'down' ? 'arrow-down-right' : 'minus';
        const sign = card.change > 0 ? '+' : '';
        trendHtml = '<span class="trend ' + dir + '"><i data-lucide="' + arrow + '"></i>' + sign + card.change + '%</span>' +
          '<span class="muted tiny">vs previous</span>';
      }
      return '<div class="card kpi tone-' + tone + '">' +
        '<div class="kpi-top"><span class="kpi-label">' + BB.escape(card.label) + '</span>' +
          '<span class="kpi-icon"><i data-lucide="' + icon + '"></i></span></div>' +
        '<div class="kpi-value">' + card.formatted + '</div>' +
        '<div class="kpi-foot">' + trendHtml + '</div>' +
      '</div>';
    }).join('');
  }

  function renderKpis(d) {
    const k = d.kpis;
    document.getElementById('kpi-strip').innerHTML =
      '<div><div class="label">Customers</div><div class="value">' + k.customers + '</div></div>' +
      '<div><div class="label">Invoices</div><div class="value">' + k.invoices + '</div></div>' +
      '<div><div class="label">Awaiting payment</div><div class="value">' + k.outstandingInvoices + '</div></div>' +
      '<div><div class="label">Unread reminders</div><div class="value">' + k.unreadReminders + '</div></div>';
  }

  /* ------------------------------------------------------------------ */
  /* Charts                                                              */
  /* ------------------------------------------------------------------ */

  function renderCharts(d) {
    const style = getComputedStyle(document.documentElement);
    const gridColor = style.getPropertyValue('--border-soft').trim() || '#1C2430';
    const incomeColor = '#22C55E';
    const expenseColor = '#F87171';
    const primary = '#7C5CFC';

    // ---- Income vs expenses (grouped bars) --------------------------
    const series = d.incomeVsExpense;
    const labels = series.labels.map((label) => series.granularity === 'day' ? BB.date(label).slice(0, 6) : label);
    BB.chart('chart-income-expense', {
      type: 'bar',
      data: {
        labels: labels,
        datasets: [
          { label: 'Income', data: series.income, backgroundColor: BB.hexToRgba(incomeColor, .82), borderRadius: 5, maxBarThickness: 18 },
          { label: 'Expenses', data: series.expense, backgroundColor: BB.hexToRgba(expenseColor, .8), borderRadius: 5, maxBarThickness: 18 }
        ]
      },
      options: {
        responsive: true, maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { grid: { display: false }, ticks: { maxRotation: 0, autoSkipPadding: 14 } },
          y: { beginAtZero: true, grid: { color: gridColor }, border: { display: false }, ticks: { callback: (v) => BB.axisMoney(v) } }
        },
        plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.dataset.label + ': ' + BB.money(c.parsed.y) } } }
      }
    });

    // ---- Expense doughnut -------------------------------------------
    const cat = d.expenseByCategory;
    if (cat.labels.length === 0) {
      document.getElementById('expense-legend').innerHTML =
        '<div class="empty-state" style="padding:16px"><div class="empty-sub">No expenses recorded in this period.</div></div>';
      BB.chart('chart-expense-doughnut', { type: 'doughnut', data: { labels: [], datasets: [] } });
    } else {
      BB.chart('chart-expense-doughnut', {
        type: 'doughnut',
        data: {
          labels: cat.labels,
          datasets: [{ data: cat.values, backgroundColor: cat.colors, borderWidth: 2, borderColor: 'transparent', hoverOffset: 6 }]
        },
        options: {
          responsive: true, maintainAspectRatio: false, cutout: '68%',
          plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.label + ': ' + BB.money(c.parsed) } } }
        }
      });
      const total = cat.values.reduce((a, b) => a + Number(b || 0), 0);
      document.getElementById('expense-legend').innerHTML = cat.labels.slice(0, 4).map((label, i) =>
        '<div class="list-row" style="padding:6px 0">' +
          '<span class="legend-dot" style="background:' + cat.colors[i] + '"></span>' +
          '<span class="grow list-title" style="font-size:12.5px">' + BB.escape(label) + '</span>' +
          '<span class="list-amount" style="font-size:12px">' + BB.money(cat.values[i]) + '</span>' +
          '<span class="tiny muted" style="width:46px;text-align:right">' +
            (total ? Math.round(Number(cat.values[i]) / total * 100) : 0) + '%</span>' +
        '</div>').join('');
    }

    // ---- Monthly cash flow -----------------------------------------
    const flow = d.cashFlow;
    const canvas = document.getElementById('chart-cashflow');
    const ctx = canvas.getContext('2d');
    BB.chart('chart-cashflow', {
      type: 'line',
      data: {
        labels: flow.labels,
        datasets: [{
          label: 'Net cash flow',
          data: flow.net,
          borderColor: primary,
          backgroundColor: BB.gradient(ctx, primary, .28),
          fill: true,
          tension: .38,
          borderWidth: 2.2,
          pointRadius: 0,
          pointHoverRadius: 4,
          pointHoverBackgroundColor: primary
        }]
      },
      options: {
        responsive: true, maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { grid: { display: false } },
          y: { grid: { color: gridColor }, border: { display: false }, ticks: { callback: (v) => BB.axisMoney(v) } }
        },
        plugins: { tooltip: { callbacks: { label: (c) => ' Net: ' + BB.money(c.parsed.y) } } }
      }
    });

    document.getElementById('savings-badge').textContent = d.savingsRate + '% saved';
    document.getElementById('savings-badge').className = 'badge ' + (d.savingsRate >= 0 ? 'badge-income' : 'badge-overdue');
    document.getElementById('cashflow-sub').textContent = 'Net movement across ' + flow.year;
  }

  /* ------------------------------------------------------------------ */
  /* Lists                                                               */
  /* ------------------------------------------------------------------ */

  function renderCategoryAnalysis(d) {
    const cats = d.expenseByCategory;
    const wrap = document.getElementById('category-analysis');
    if (!cats.labels.length) {
      wrap.innerHTML = '<div class="empty-state" style="padding:20px"><div class="empty-title">No spending yet</div>' +
        '<div class="empty-sub">Add an expense to see the breakdown.</div></div>';
      return;
    }
    const total = cats.values.reduce((a, b) => a + Number(b || 0), 0) || 1;
    wrap.innerHTML = cats.labels.slice(0, 6).map((label, i) => {
      const amount = Number(cats.values[i] || 0);
      const pct = Math.round(amount / total * 100);
      return '<div style="margin-bottom:13px">' +
        '<div class="flex-between" style="margin-bottom:5px">' +
          '<span style="font-size:12.5px;font-weight:540">' + BB.escape(label) + '</span>' +
          '<span class="tiny muted mono">' + BB.money(amount) + '</span>' +
        '</div>' +
        '<div class="progress"><span style="width:' + Math.max(2, pct) + '%;background:' + cats.colors[i] + '"></span></div>' +
      '</div>';
    }).join('');
  }

  function renderRecentTransactions(d) {
    const wrap = document.getElementById('recent-transactions');
    if (!d.recentTransactions.length) {
      wrap.innerHTML = '<div class="empty-state" style="padding:20px">' +
        '<div class="empty-icon"><i data-lucide="receipt"></i></div>' +
        '<div class="empty-title">No transactions yet</div>' +
        '<div class="empty-sub">Record your first income or expense to get started.</div>' +
        '<div class="flex gap-10" style="justify-content:center;margin-top:12px">' +
          '<a class="btn btn-sm" href="/income.html?new=1">Add income</a>' +
          '<a class="btn btn-sm" href="/expenses.html?new=1">Add expense</a></div></div>';
      return;
    }
    wrap.innerHTML = d.recentTransactions.map((t) =>
      '<div class="list-row">' +
        '<span class="kpi-icon" style="width:32px;height:32px;border-radius:9px;background:' + BB.hexToRgba(t.color || '#7C5CFC', .14) + '">' +
          '<i data-lucide="' + (t.type === 'INCOME' ? 'arrow-down-left' : 'arrow-up-right') + '" style="color:' + (t.type === 'INCOME' ? '#22C55E' : '#F87171') + '"></i></span>' +
        '<div class="grow"><div class="list-title">' + BB.escape(t.description || t.category) + '</div>' +
          '<div class="list-sub">' + BB.escape(t.category || '') + ' · ' + BB.date(t.date) + '</div></div>' +
        '<span class="list-amount ' + (t.type === 'INCOME' ? 'amount-pos' : 'amount-neg') + '">' + t.formatted + '</span>' +
      '</div>').join('');
  }

  function renderAttention(d) {
    const wrap = document.getElementById('attention-list');
    let rows = [];
    if (state.attention === 'upcoming') {
      rows = d.upcomingInvoices.map((inv) =>
        '<a class="list-row" href="/invoices.html?invoice=' + inv.invoiceId + '">' +
          '<div class="grow"><div class="list-title">' + BB.escape(inv.invoiceNumber) + ' · ' + BB.escape(inv.customer || '') + '</div>' +
          '<div class="list-sub">Due ' + BB.escape(inv.prettyDueDate) + '</div></div>' +
          '<span class="list-amount">' + inv.formatted + '</span>' +
        '</a>');
    } else if (state.attention === 'overdue') {
      rows = d.overdueInvoices.map((inv) =>
        '<a class="list-row" href="/invoices.html?invoice=' + inv.invoiceId + '">' +
          '<div class="grow"><div class="list-title">' + BB.escape(inv.invoiceNumber) + ' · ' + BB.escape(inv.customer || '') + '</div>' +
          '<div class="list-sub">Was due ' + BB.escape(inv.prettyDueDate) + '</div></div>' +
          '<span class="list-amount amount-neg">' + inv.formatted + '</span>' +
        '</a>');
    } else {
      rows = d.reminders.map((r) =>
        '<a class="list-row" href="' + BB.escape(r.link || '/reminders.html') + '">' +
          '<span class="notif-icon"><i data-lucide="bell"></i></span>' +
          '<div class="grow"><div class="list-title">' + BB.escape(r.title || 'Reminder') + '</div>' +
          '<div class="list-sub">' + BB.escape(r.prettyDate || '') + '</div></div>' +
        '</a>');
    }
    wrap.innerHTML = rows.length ? rows.join('') :
      '<div class="empty-state" style="padding:22px"><div class="empty-sub">Nothing here — you are all caught up.</div></div>';
    BB.icons();
  }

  function renderRecentInvoices(d) {
    const body = document.getElementById('recent-invoices');
    if (!d.recentInvoices.length) {
      body.innerHTML = '<tr><td colspan="5"><div class="empty-state" style="padding:24px">' +
        '<div class="empty-title">No invoices yet</div>' +
        '<div class="empty-sub">Create your first invoice to start billing customers.</div>' +
        '<a class="btn btn-sm btn-primary" style="margin-top:10px" href="/invoices.html?new=1">Create invoice</a></div></td></tr>';
      return;
    }
    body.innerHTML = d.recentInvoices.map((inv) =>
      '<tr onclick="location.href=\'/invoices.html?invoice=' + inv.invoiceId + '\'" style="cursor:pointer">' +
        '<td class="mono" style="font-size:12.5px">' + BB.escape(inv.invoiceNumber) + '</td>' +
        '<td>' + BB.escape(inv.customer || '—') + '</td>' +
        '<td class="muted">' + BB.escape(inv.prettyDueDate || '—') + '</td>' +
        '<td><span class="badge ' + BB.statusClass(inv.status) + '">' + BB.statusLabel(inv.status) + '</span></td>' +
        '<td class="num">' + inv.formatted + '</td>' +
      '</tr>').join('');
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  shell.topbar.querySelectorAll('[data-range]').forEach((btn) => {
    btn.addEventListener('click', () => {
      shell.topbar.querySelectorAll('[data-range]').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      load(btn.dataset.range);
    });
  });

  document.querySelectorAll('[data-attention]').forEach((tab) => {
    tab.addEventListener('click', () => {
      document.querySelectorAll('[data-attention]').forEach((t) => t.classList.remove('active'));
      tab.classList.add('active');
      state.attention = tab.dataset.attention;
      renderAttention(state.data);
    });
  });

  load('this_month');
})();
