/* Financial reports page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'reports',
    title: 'Financial reports',
    subtitle: 'Period summaries, trends and exports'
  });
  if (!shell) return;

  const state = {
    period: 'monthly',
    from: BB.monthStart(),
    to: BB.today(),
    year: new Date().getFullYear(),
    data: null
  };

  const els = {
    from: document.getElementById('from'),
    to: document.getElementById('to'),
    year: document.getElementById('year'),
    customRange: document.getElementById('custom-range'),
    rangeLabel: document.getElementById('range-label'),
    summary: document.getElementById('summary-cards')
  };

  const METHOD_COLORS = {
    CASH: '#22C55E', UPI: '#7C5CFC', CARD: '#38BDF8',
    DEBIT_CARD: '#14B8A6', CREDIT_CARD: '#F59E0B', BANK_TRANSFER: '#EC4899'
  };
  const methodLabel = (value) => ({
    CASH: 'Cash', UPI: 'UPI', CARD: 'Card', DEBIT_CARD: 'Debit card',
    CREDIT_CARD: 'Credit card', BANK_TRANSFER: 'Bank transfer'
  }[value] || value || 'Other');

  els.from.value = state.from;
  els.to.value = state.to;

  for (let y = new Date().getFullYear(); y >= new Date().getFullYear() - 5; y--) {
    els.year.innerHTML += '<option value="' + y + '">' + y + '</option>';
  }
  els.year.value = String(state.year);

  BB.chartDefaults();

  /* ------------------------------------------------------------------ */
  /* Load                                                                */
  /* ------------------------------------------------------------------ */

  async function load() {
    const query = new URLSearchParams();
    query.set('period', state.period);
    query.set('year', state.year);
    if (state.period === 'custom') {
      query.set('from', state.from);
      query.set('to', state.to);
    }
    try {
      state.data = await BB.api('/reports?' + query.toString());
      render();
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function render() {
    const d = state.data;
    renderSummary(d);
    renderCharts(d);
    renderCategoryTables(d);
    renderCustomers(d);
    renderOutstanding(d);
    els.rangeLabel.textContent = BB.date(d.range.from) + ' → ' + BB.date(d.range.to);
    document.getElementById('daily-sub').textContent =
      BB.date(d.range.from) + ' → ' + BB.date(d.range.to);
    document.getElementById('year-sub').textContent = 'Calendar year ' + d.yearly.year;
  }

  function renderSummary(d) {
    const s = d.summary;
    const net = Number(s.net || 0);
    const cards = [
      { label: 'Total income', value: BB.money(s.income), tone: 'income', icon: 'trending-up',
        foot: (s.transactionCount || 0) + ' ledger entries' },
      { label: 'Total expenses', value: BB.money(s.expense), tone: 'expense', icon: 'trending-down',
        foot: 'Across ' + (d.expenseCategories || []).length + ' categories' },
      { label: 'Net cash flow', value: BB.money(net), tone: net >= 0 ? 'income' : 'expense', icon: 'activity',
        foot: 'Savings rate ' + Number(s.savingsRate || 0) + '%' },
      { label: 'Invoice revenue', value: BB.money(s.invoiceRevenue), tone: 'primary', icon: 'banknote',
        foot: 'Payments received in period' },
      { label: 'Invoiced', value: BB.money(s.invoiced), tone: 'primary', icon: 'file-text',
        foot: 'Invoices dated in period' },
      { label: 'Outstanding', value: BB.money(s.outstanding), tone: 'warning', icon: 'clock',
        foot: 'All unpaid balances' }
    ];
    els.summary.innerHTML = cards.map((card) =>
      '<div class="card kpi tone-' + card.tone + '">' +
        '<div class="kpi-top"><span class="kpi-label">' + card.label + '</span>' +
          '<span class="kpi-icon"><i data-lucide="' + card.icon + '"></i></span></div>' +
        '<div class="kpi-value">' + card.value + '</div>' +
        '<div class="kpi-foot">' + BB.escape(card.foot) + '</div>' +
      '</div>').join('');
  }

  function renderCharts(d) {
    const style = getComputedStyle(document.documentElement);
    const gridColor = style.getPropertyValue('--border-soft').trim() || '#1C2430';
    const income = '#22C55E';
    const expense = '#F87171';

    // ---- Yearly grouped bars --------------------------------------
    BB.chart('chart-yearly', {
      type: 'bar',
      data: {
        labels: d.yearly.labels,
        datasets: [
          { label: 'Income', data: d.yearly.income, backgroundColor: BB.hexToRgba(income, .82), borderRadius: 5, maxBarThickness: 16 },
          { label: 'Expenses', data: d.yearly.expense, backgroundColor: BB.hexToRgba(expense, .8), borderRadius: 5, maxBarThickness: 16 }
        ]
      },
      options: {
        responsive: true, maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { grid: { display: false } },
          y: { beginAtZero: true, grid: { color: gridColor }, border: { display: false }, ticks: { callback: (v) => BB.axisMoney(v) } }
        },
        plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.dataset.label + ': ' + BB.money(c.parsed.y) } } }
      }
    });

    // ---- Daily lines ----------------------------------------------
    const dailyLabels = d.daily.labels.map((label) => BB.date(label).slice(0, 6));
    BB.chart('chart-daily', {
      type: 'line',
      data: {
        labels: dailyLabels,
        datasets: [
          {
            label: 'Income', data: d.daily.income, borderColor: income,
            backgroundColor: BB.hexToRgba(income, .12), fill: true, tension: .35,
            borderWidth: 2, pointRadius: 0, pointHoverRadius: 4
          },
          {
            label: 'Expenses', data: d.daily.expense, borderColor: expense,
            backgroundColor: BB.hexToRgba(expense, .1), fill: true, tension: .35,
            borderWidth: 2, pointRadius: 0, pointHoverRadius: 4
          }
        ]
      },
      options: {
        responsive: true, maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { grid: { display: false }, ticks: { maxTicksLimit: 10, maxRotation: 0 } },
          y: { beginAtZero: true, grid: { color: gridColor }, border: { display: false }, ticks: { callback: (v) => BB.axisMoney(v) } }
        },
        plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.dataset.label + ': ' + BB.money(c.parsed.y) } } }
      }
    });

    // ---- Expense categories doughnut ------------------------------
    const cats = d.expenseCategories || [];
    if (cats.length) {
      BB.chart('chart-expenses', {
        type: 'doughnut',
        data: {
          labels: cats.map((c) => c.category),
          datasets: [{ data: cats.map((c) => c.amount), backgroundColor: cats.map((c) => c.color || '#7C5CFC'),
            borderWidth: 2, borderColor: 'transparent', hoverOffset: 5 }]
        },
        options: { responsive: true, maintainAspectRatio: false, cutout: '66%',
          plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.label + ': ' + BB.money(c.parsed) } } } }
      });
      document.getElementById('expense-legend').innerHTML = cats.slice(0, 5).map((c) =>
        '<div class="list-row" style="padding:5px 0">' +
          '<span class="legend-dot" style="background:' + (c.color || '#7C5CFC') + '"></span>' +
          '<span class="grow list-title" style="font-size:12.5px">' + BB.escape(c.category) + '</span>' +
          '<span class="list-amount" style="font-size:12px">' + BB.money(c.amount) + '</span>' +
          '<span class="tiny muted" style="width:52px;text-align:right">' + Number(c.share || 0).toFixed(1) + '%</span>' +
        '</div>').join('');
    } else {
      BB.chart('chart-expenses', { type: 'doughnut', data: { labels: [], datasets: [] } });
      document.getElementById('expense-legend').innerHTML =
        '<div class="tiny muted" style="padding:8px 0">No expenses in this period.</div>';
    }

    // ---- Payment methods doughnut ---------------------------------
    const methods = d.payments || [];
    if (methods.length) {
      BB.chart('chart-methods', {
        type: 'doughnut',
        data: {
          labels: methods.map((m) => methodLabel(m.method)),
          datasets: [{ data: methods.map((m) => m.total),
            backgroundColor: methods.map((m) => METHOD_COLORS[m.method] || '#7C5CFC'),
            borderWidth: 2, borderColor: 'transparent', hoverOffset: 5 }]
        },
        options: { responsive: true, maintainAspectRatio: false, cutout: '66%',
          plugins: { tooltip: { callbacks: { label: (c) => ' ' + c.label + ': ' + BB.money(c.parsed) } } } }
      });
      const total = methods.reduce((sum, m) => sum + Number(m.total || 0), 0);
      document.getElementById('method-legend').innerHTML = methods.map((m) =>
        '<div class="list-row" style="padding:5px 0">' +
          '<span class="legend-dot" style="background:' + (METHOD_COLORS[m.method] || '#7C5CFC') + '"></span>' +
          '<span class="grow list-title" style="font-size:12.5px">' + methodLabel(m.method) +
            ' <span class="list-sub">(' + m.count + ')</span></span>' +
          '<span class="list-amount" style="font-size:12px">' + BB.money(m.total) + '</span>' +
          '<span class="tiny muted" style="width:52px;text-align:right">' +
            (total ? (Number(m.total) / total * 100).toFixed(1) : 0) + '%</span>' +
        '</div>').join('');
    } else {
      BB.chart('chart-methods', { type: 'doughnut', data: { labels: [], datasets: [] } });
      document.getElementById('method-legend').innerHTML =
        '<div class="tiny muted" style="padding:8px 0">No invoice payments in this period.</div>';
    }
  }

  function categoryRows(list) {
    if (!list || !list.length) {
      return '<tr><td colspan="4"><div class="table-empty">No data for this period.</div></td></tr>';
    }
    return list.map((c) =>
      '<tr><td><span class="flex gap-6"><span class="legend-dot" style="background:' +
        (c.color || '#7C5CFC') + '"></span>' + BB.escape(c.category) + '</span></td>' +
      '<td class="num muted">' + c.count + '</td>' +
      '<td class="num">' + BB.money(c.amount) + '</td>' +
      '<td class="num muted">' + Number(c.share || 0).toFixed(1) + '%</td></tr>').join('');
  }

  function renderCategoryTables(d) {
    document.getElementById('income-categories').innerHTML = categoryRows(d.incomeCategories);
    document.getElementById('expense-categories').innerHTML = categoryRows(d.expenseCategories);
  }

  function renderCustomers(d) {
    const rows = d.customers || [];
    document.getElementById('customers').innerHTML = rows.length
      ? rows.map((c) =>
        '<tr><td>' + BB.escape(c.customer || '—') + '</td>' +
        '<td class="num muted">' + (c.invoiceCount || 0) + '</td>' +
        '<td class="num">' + BB.money(c.billed) + '</td>' +
        '<td class="num ' + (Number(c.outstanding) > 0 ? 'amount-neg' : 'muted') + '">' +
          BB.money(c.outstanding) + '</td></tr>').join('')
      : '<tr><td colspan="4"><div class="table-empty">No customers yet.</div></td></tr>';
  }

  function renderOutstanding(d) {
    const rows = d.outstanding || [];
    document.getElementById('outstanding-sub').textContent =
      rows.length + ' invoice' + (rows.length === 1 ? '' : 's') + ' · ' + BB.money(d.totalOutstanding);
    document.getElementById('outstanding').innerHTML = rows.length
      ? rows.slice(0, 12).map((inv) =>
        '<tr><td class="mono" style="font-size:12px">' + BB.escape(inv.invoiceNumber) + '</td>' +
        '<td>' + BB.escape(inv.customer || '—') + '</td>' +
        '<td class="muted' + (inv.overdue ? ' amount-neg' : '') + '">' + BB.date(inv.dueDate) + '</td>' +
        '<td class="num ' + (Number(inv.outstanding) > 0 ? 'amount-neg' : 'muted') + '">' +
          inv.outstandingFormatted + '</td></tr>').join('')
      : '<tr><td colspan="4"><div class="table-empty">Nothing outstanding — nicely done.</div></td></tr>';
  }

  /* ------------------------------------------------------------------ */
  /* Exports                                                             */
  /* ------------------------------------------------------------------ */

  function exportQuery() {
    const q = new URLSearchParams();
    q.set('period', state.period);
    if (state.period === 'custom') {
      q.set('from', state.from);
      q.set('to', state.to);
    }
    return q.toString();
  }

  function companyName() {
    const u = BB.user || {};
    return u.businessName || u.name || 'BillBuddy';
  }

  function downloadCsv() {
    BB.download('/reports/export?' + exportQuery(),
      'billbuddy-report-' + state.data.range.from + '-to-' + state.data.range.to + '.csv')
      .catch((err) => BB.toast(err.message, 'error'));
  }

  function downloadPdf() {
    const d = state.data;
    const s = d.summary;
    BB.pdf({
      filename: 'billbuddy-report-' + d.range.from + '-to-' + d.range.to + '.pdf',
      draw: (ctx) => {
        BB.doc.header(ctx, 'REPORT', BB.date(d.range.from) + ' → ' + BB.date(d.range.to), [
          { label: 'Prepared for', value: companyName() },
          { label: 'Period', value: state.period.toUpperCase() },
          { label: 'Generated', value: BB.date(BB.today()) },
          { label: 'Currency', value: 'INR (₹)' }
        ]);

        BB.doc.sectionTitle(ctx, 'Key metrics', 178);
        const metrics = [
          ['Total income', BB.money(s.income)],
          ['Total expenses', BB.money(s.expense)],
          ['Net cash flow', BB.money(s.net)],
          ['Invoice revenue', BB.money(s.invoiceRevenue)],
          ['Invoiced value', BB.money(s.invoiced)],
          ['Outstanding', BB.money(s.outstanding)],
          ['Savings rate', Number(s.savingsRate || 0) + '%'],
          ['Ledger entries', String(s.transactionCount || 0)]
        ];
        let y = 206;
        metrics.forEach((row, index) => {
          BB.doc.row(ctx, y, [row[0], row[1]], {
            widths: [500, 288], size: 11, bold: index === 2, color: index === 2 ? '#0B1220' : undefined
          });
          y += 23;
        });

        y += 12;
        BB.doc.sectionTitle(ctx, 'Expense categories', y);
        y += 26;
        BB.doc.row(ctx, y, ['Category', 'Entries', 'Amount', 'Share'], {
          widths: [420, 100, 168, 100], bold: true, size: 10, color: '#64748B'
        });
        y += 22;
        (d.expenseCategories || []).slice(0, 12).forEach((c) => {
          BB.doc.row(ctx, y, [c.category, String(c.count), BB.money(c.amount), Number(c.share || 0).toFixed(1) + '%'],
            { widths: [420, 100, 168, 100], size: 11 });
          y += 21;
        });
        if (!(d.expenseCategories || []).length) {
          ctx.fillStyle = '#64748B';
          ctx.font = '400 11px Inter, Segoe UI, sans-serif';
          ctx.fillText('No expenses recorded in this period.', 56, y);
          y += 21;
        }

        y = Math.max(y + 16, 880);
        BB.doc.sectionTitle(ctx, 'Top customers', y);
        y += 26;
        BB.doc.row(ctx, y, ['Customer', 'Invoices', 'Billed', 'Outstanding'], {
          widths: [380, 110, 160, 138], bold: true, size: 10, color: '#64748B'
        });
        y += 22;
        (d.customers || []).slice(0, 8).forEach((c) => {
          BB.doc.row(ctx, y, [c.customer || '—', String(c.invoiceCount || 0),
            BB.money(c.billed), BB.money(c.outstanding)], { widths: [380, 110, 160, 138], size: 11 });
          y += 21;
        });

        BB.doc.footer(ctx, companyName() + ' · financial report');
      }
    });
  }

  function printReport() {
    const d = state.data;
    const s = d.summary;
    const esc = BB.escape;
    const catRows = (list) => (list || []).map((c) =>
      '<tr><td>' + esc(c.category) + '</td><td class="r">' + c.count + '</td><td class="r">' +
      BB.money(c.amount) + '</td><td class="r">' + Number(c.share || 0).toFixed(1) + '%</td></tr>').join('') ||
      '<tr><td colspan="4" class="muted">No data.</td></tr>';
    const customerRows = (d.customers || []).slice(0, 15).map((c) =>
      '<tr><td>' + esc(c.customer || '—') + '</td><td class="r">' + (c.invoiceCount || 0) +
      '</td><td class="r">' + BB.money(c.billed) + '</td><td class="r">' + BB.money(c.outstanding) + '</td></tr>').join('') ||
      '<tr><td colspan="4" class="muted">No customers.</td></tr>';

    const css =
      '@page{size:A4;margin:14mm}body{font-family:Inter,Segoe UI,sans-serif;color:#0B1220;margin:0;font-size:12px}' +
      'h1{font-size:24px;margin:0 0 2px}h2{font-size:13px;margin:26px 0 8px;letter-spacing:.02em}' +
      '.sub{color:#64748B;font-size:11px;margin-bottom:18px}' +
      '.head{display:flex;justify-content:space-between;border-bottom:2px solid #0B1220;padding-bottom:14px}' +
      '.brand{font-size:15px;font-weight:750}.muted{color:#64748B}' +
      '.grid{display:grid;grid-template-columns:repeat(4,1fr);gap:10px;margin-top:16px}' +
      '.kpi{border:1px solid #E2E8F0;border-radius:8px;padding:10px}' +
      '.kpi .l{font-size:9px;text-transform:uppercase;letter-spacing:.07em;color:#94A3B8}' +
      '.kpi .v{font-size:14px;font-weight:700;margin-top:3px}' +
      'table{width:100%;border-collapse:collapse;margin-top:6px}' +
      'th{text-align:left;font-size:9px;text-transform:uppercase;letter-spacing:.06em;color:#94A3B8;' +
        'border-bottom:1.5px solid #0B1220;padding:6px}' +
      'td{padding:6px;border-bottom:1px solid #EEF2F7}' +
      '.r{text-align:right}.foot{margin-top:28px;color:#94A3B8;font-size:9px;display:flex;justify-content:space-between}' +
      '@media print{body{font-size:11px}}';

    const win = window.open('', '_blank', 'width=920,height=1100');
    if (!win) {
      BB.toast('Your browser blocked the print window. Allow pop-ups for localhost.', 'warning');
      return;
    }
    win.document.open();
    win.document.write('<!DOCTYPE html><html><head><meta charset="UTF-8"><title>BillBuddy report</title>' +
      '<style>' + css + '</style></head><body>' +
      '<div class="head"><div><div class="brand">' + esc(companyName()) + '</div>' +
        '<div class="muted">Your finances, simplified.</div></div>' +
        '<div style="text-align:right"><h1>Financial report</h1>' +
        '<div class="sub" style="margin:0">' + BB.date(d.range.from) + ' → ' + BB.date(d.range.to) +
        ' · ' + state.period + '</div></div></div>' +
      '<div class="grid">' +
        '<div class="kpi"><div class="l">Income</div><div class="v">' + BB.money(s.income) + '</div></div>' +
        '<div class="kpi"><div class="l">Expenses</div><div class="v">' + BB.money(s.expense) + '</div></div>' +
        '<div class="kpi"><div class="l">Net</div><div class="v">' + BB.money(s.net) + '</div></div>' +
        '<div class="kpi"><div class="l">Invoice revenue</div><div class="v">' + BB.money(s.invoiceRevenue) + '</div></div>' +
        '<div class="kpi"><div class="l">Invoiced</div><div class="v">' + BB.money(s.invoiced) + '</div></div>' +
        '<div class="kpi"><div class="l">Outstanding</div><div class="v">' + BB.money(s.outstanding) + '</div></div>' +
        '<div class="kpi"><div class="l">Savings rate</div><div class="v">' + Number(s.savingsRate || 0) + '%</div></div>' +
        '<div class="kpi"><div class="l">Entries</div><div class="v">' + (s.transactionCount || 0) + '</div></div>' +
      '</div>' +
      '<h2>Income categories</h2><table><thead><tr><th>Category</th><th class="r">Entries</th>' +
        '<th class="r">Amount</th><th class="r">Share</th></tr></thead><tbody>' +
        catRows(d.incomeCategories) + '</tbody></table>' +
      '<h2>Expense categories</h2><table><thead><tr><th>Category</th><th class="r">Entries</th>' +
        '<th class="r">Amount</th><th class="r">Share</th></tr></thead><tbody>' +
        catRows(d.expenseCategories) + '</tbody></table>' +
      '<h2>Customer-wise billing</h2><table><thead><tr><th>Customer</th><th class="r">Invoices</th>' +
        '<th class="r">Billed</th><th class="r">Outstanding</th></tr></thead><tbody>' +
        customerRows + '</tbody></table>' +
      '<div class="foot"><span>BillBuddy · ' + esc(companyName()) + '</span><span>Generated ' +
        BB.date(BB.today()) + '</span></div>' +
      '<script>window.onload=function(){setTimeout(function(){window.print();},250);};<\/script>' +
      '</body></html>');
    win.document.close();
    win.focus();
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.querySelectorAll('[data-period]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-period]').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      state.period = btn.dataset.period;
      els.customRange.style.display = state.period === 'custom' ? 'flex' : 'none';
      if (state.period !== 'custom') load();
    });
  });

  document.getElementById('apply-range').addEventListener('click', () => {
    if (!els.from.value || !els.to.value) {
      BB.toast('Choose both dates for a custom report.', 'warning');
      return;
    }
    if (els.from.value > els.to.value) {
      BB.toast('The From date cannot be after the To date.', 'warning');
      return;
    }
    state.from = els.from.value;
    state.to = els.to.value;
    load();
  });

  els.year.addEventListener('change', () => {
    state.year = Number(els.year.value);
    load();
  });

  document.getElementById('csv-btn').addEventListener('click', downloadCsv);
  document.getElementById('pdf-btn').addEventListener('click', downloadPdf);
  document.getElementById('print-btn').addEventListener('click', printReport);

  await load();
})();
