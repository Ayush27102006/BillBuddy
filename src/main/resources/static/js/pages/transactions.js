/* Transaction History page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'transactions',
    title: 'Transaction history',
    subtitle: 'Search, filter and audit every entry'
  });
  if (!shell) return;

  const METHODS = [['CASH', 'Cash'], ['UPI', 'UPI'], ['CARD', 'Card'], ['DEBIT_CARD', 'Debit card'],
    ['CREDIT_CARD', 'Credit card'], ['BANK_TRANSFER', 'Bank transfer']];
  const methodLabel = (value) => (METHODS.find((m) => m[0] === value) || ['', value || '—'])[1];

  const state = { page: 1, size: 25, data: null, categories: [] };

  const els = {
    search: document.getElementById('search'),
    type: document.getElementById('type'),
    category: document.getElementById('category'),
    sort: document.getElementById('sort'),
    from: document.getElementById('from'),
    to: document.getElementById('to'),
    min: document.getElementById('min'),
    max: document.getElementById('max'),
    size: document.getElementById('size'),
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats'),
    pageLabel: document.getElementById('page-label'),
    pageButtons: document.getElementById('page-buttons'),
    prev: document.getElementById('prev'),
    next: document.getElementById('next'),
    activeFilter: document.getElementById('active-filter')
  };

  if (BB.qs('q')) els.search.value = BB.qs('q');
  if (BB.qs('type')) els.type.value = BB.qs('type');

  async function loadCategories() {
    try {
      const data = await BB.api('/categories?withStats=true');
      state.categories = data.categories || [];
      els.category.innerHTML = '<option value="">All categories</option>' +
        state.categories.map((c) => '<option value="' + c.categoryId + '">' +
          BB.escape(c.name) + ' (' + c.type.toLowerCase() + ')</option>').join('');
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function params(page) {
    const [sort, dir] = els.sort.value.split(':');
    const query = new URLSearchParams();
    if (els.search.value.trim()) query.set('search', els.search.value.trim());
    if (els.type.value) query.set('type', els.type.value);
    if (els.category.value) query.set('categoryId', els.category.value);
    if (els.from.value) query.set('from', els.from.value);
    if (els.to.value) query.set('to', els.to.value);
    if (els.min.value) query.set('minAmount', els.min.value);
    if (els.max.value) query.set('maxAmount', els.max.value);
    query.set('sort', sort);
    query.set('dir', dir);
    query.set('page', page || state.page);
    query.set('size', state.size);
    return query.toString();
  }

  async function load() {
    try {
      const data = await BB.api('/transactions?' + params());
      state.data = data;
      state.page = data.page;
      renderStats(data);
      renderRows(data);
      renderPagination(data);
      renderFilterNote();
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats(data) {
    const t = data.totals || {};
    const net = Number(t.income || 0) - Number(t.expense || 0);
    els.stats.innerHTML =
      '<div><div class="label">Matching entries</div><div class="value">' + data.total + '</div></div>' +
      '<div><div class="label">Income</div><div class="value amount-pos">' + BB.money(t.income) + '</div></div>' +
      '<div><div class="label">Expenses</div><div class="value amount-neg">' + BB.money(t.expense) + '</div></div>' +
      '<div><div class="label">Net</div><div class="value ' + (net >= 0 ? 'amount-pos' : 'amount-neg') + '">' +
        BB.money(net) + '</div></div>';
  }

  function renderRows(data) {
    const rows = data.transactions || [];
    if (!rows.length) {
      els.rows.innerHTML = BB.emptyRow(7, 'No matching transactions',
        'Adjust the filters, or add income and expenses to build your history.');
      return;
    }
    els.rows.innerHTML = rows.map((t) => {
      const income = t.type === 'INCOME';
      return '<tr data-id="' + t.transactionId + '" style="cursor:pointer">' +
        '<td class="muted">' + BB.date(t.date) + '</td>' +
        '<td><span class="badge ' + (income ? 'badge-income' : 'badge-expense') + '">' + t.type + '</span></td>' +
        '<td><span class="flex gap-6"><span class="legend-dot" style="background:' + (t.color || '#7C5CFC') + '"></span>' +
          BB.escape(t.category || '—') + '</span></td>' +
        '<td><div class="list-title" style="max-width:320px">' + BB.escape(t.description || '—') + '</div></td>' +
        '<td class="muted">' + methodLabel(t.paymentMethod) + '</td>' +
        '<td class="num ' + (income ? 'amount-pos' : 'amount-neg') + '">' +
          (income ? '+' : '−') + t.formatted + '</td>' +
        '<td><div class="row-actions">' +
          '<button class="btn btn-sm btn-ghost" data-view title="View"><i data-lucide="eye"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-edit title="Edit"><i data-lucide="pencil"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
        '</div></td>' +
      '</tr>';
    }).join('');

    els.rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const record = rows.find((t) => t.transactionId === Number(row.dataset.id));
      row.addEventListener('click', () => openDetail(record));
      row.querySelector('[data-view]').addEventListener('click', (e) => { e.stopPropagation(); openDetail(record); });
      row.querySelector('[data-edit]').addEventListener('click', (e) => { e.stopPropagation(); openForm(record); });
      row.querySelector('[data-delete]').addEventListener('click', (e) => { e.stopPropagation(); remove(record); });
    });
  }

  function renderPagination(data) {
    const from = data.total === 0 ? 0 : (data.page - 1) * data.size + 1;
    const to = Math.min(data.page * data.size, data.total);
    els.pageLabel.textContent = data.total === 0 ? 'No records'
      : 'Showing ' + from + '–' + to + ' of ' + data.total;
    els.prev.disabled = data.page <= 1;
    els.next.disabled = data.page >= data.totalPages;

    const pages = [];
    const total = data.totalPages;
    const current = data.page;
    for (let p = 1; p <= total; p++) {
      if (p === 1 || p === total || Math.abs(p - current) <= 1) pages.push(p);
      else if (pages[pages.length - 1] !== '…') pages.push('…');
    }
    els.pageButtons.innerHTML = pages.map((p) =>
      p === '…'
        ? '<span class="tiny muted" style="align-self:center">…</span>'
        : '<button class="btn btn-sm' + (p === current ? ' btn-primary' : '') + '" data-page="' + p + '">' + p + '</button>').join('');
    els.pageButtons.querySelectorAll('[data-page]').forEach((btn) => {
      btn.addEventListener('click', () => { state.page = Number(btn.dataset.page); load(); });
    });
  }

  function renderFilterNote() {
    const parts = [];
    if (els.search.value.trim()) parts.push('“' + els.search.value.trim() + '”');
    if (els.type.value) parts.push(els.type.value.toLowerCase());
    if (els.category.value) {
      const c = state.categories.find((x) => x.categoryId === Number(els.category.value));
      if (c) parts.push(c.name);
    }
    if (els.from.value || els.to.value) parts.push(BB.date(els.from.value) + ' → ' + BB.date(els.to.value));
    els.activeFilter.textContent = parts.length ? 'Filtered by ' + parts.join(' · ') : 'All transactions';
  }

  /* ------------------------------------------------------------------ */
  /* Detail / edit                                                       */
  /* ------------------------------------------------------------------ */

  function openDetail(t) {
    const income = t.type === 'INCOME';
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="flex-between mb-16" style="align-items:flex-start">' +
        '<div><div style="font-size:26px;font-weight:700;letter-spacing:-.035em" class="' +
          (income ? 'amount-pos' : 'amount-neg') + '">' + (income ? '+' : '−') + t.formatted + '</div>' +
          '<div class="muted tiny">' + BB.date(t.date) + ' · transaction #' + t.transactionId + '</div></div>' +
        '<span class="badge ' + (income ? 'badge-income' : 'badge-expense') + '">' + t.type + '</span>' +
      '</div>' +
      '<div class="form-grid">' +
        '<div class="field"><label>Category</label><div class="input flex gap-6">' +
          '<span class="legend-dot" style="background:' + (t.color || '#7C5CFC') + '"></span>' +
          BB.escape(t.category || '—') + '</div></div>' +
        '<div class="field"><label>Payment method</label><div class="input">' + methodLabel(t.paymentMethod) + '</div></div>' +
        '<div class="field span-2"><label>Description</label><div class="input">' + BB.escape(t.description || '—') + '</div></div>' +
        '<div class="field span-2"><label>Notes</label><div class="input" style="min-height:58px">' +
          BB.escape(t.notes || 'No notes') + '</div></div>' +
      '</div>';

    const modal = BB.modal({ title: 'Transaction details', body });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML =
      '<button class="btn btn-danger" data-delete><i data-lucide="trash-2"></i> Delete</button>' +
      '<button class="btn" data-close>Close</button>' +
      '<button class="btn btn-primary" data-edit><i data-lucide="pencil"></i> Edit</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-close]').onclick = modal.close;
    footer.querySelector('[data-edit]').onclick = () => { modal.close(); openForm(t); };
    footer.querySelector('[data-delete]').onclick = () => { modal.close(); remove(t); };
    BB.icons(modal.root);
  }

  function openForm(t) {
    if (!t) return;
    const categories = state.categories.filter((c) => c.type === t.type);
    if (!categories.length) {
      BB.toast('No categories exist for this type.', 'warning');
      return;
    }
    const body = document.createElement('div');
    body.innerHTML =
      '<form id="txn-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Amount (₹)</label>' +
          '<input class="input" name="amount" type="number" min="0.01" step="0.01" value="' + BB.escape(t.amount) + '" required></div>' +
        '<div class="field"><label>Category</label><select class="select" name="categoryId">' +
          categories.map((c) => '<option value="' + c.categoryId + '"' +
            (Number(t.categoryId) === c.categoryId ? ' selected' : '') + '>' + BB.escape(c.name) + '</option>').join('') +
        '</select></div>' +
        '<div class="field"><label>Date</label><input class="input" name="date" type="date" value="' +
          BB.escape(t.date) + '" required></div>' +
        '<div class="field span-2"><label>Description</label>' +
          '<input class="input" name="description" maxlength="255" value="' + BB.escape(t.description || '') + '"></div>' +
        '<div class="field"><label>Payment method</label><select class="select" name="paymentMethod">' +
          METHODS.map(([v, l]) => '<option value="' + v + '"' +
            (t.paymentMethod === v ? ' selected' : '') + '>' + l + '</option>').join('') +
        '</select></div>' +
        '<div class="field"><label>Notes</label><input class="input" name="notes" value="' +
          BB.escape(t.notes || '') + '"></div>' +
      '</form>';

    const modal = BB.modal({ title: 'Edit transaction', body });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save>Save changes</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const form = body.querySelector('form');
      const payload = {
        categoryId: Number(form.categoryId.value),
        amount: Number(form.amount.value),
        description: form.description.value.trim(),
        date: form.date.value,
        paymentMethod: form.paymentMethod.value,
        notes: form.notes.value.trim()
      };
      if (!payload.amount || payload.amount <= 0 || !payload.date) {
        BB.toast('Enter a valid amount and date.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        await BB.api('/transactions/' + t.transactionId, { method: 'PUT', body: payload });
        BB.toast('Transaction updated.', 'success');
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };
  }

  async function remove(t) {
    const ok = await BB.confirm({
      title: 'Delete transaction?',
      message: 'Remove ' + t.formatted + ' from ' + (t.category || 'this category') + '? This cannot be undone.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/transactions/' + t.transactionId, { method: 'DELETE' });
      BB.toast('Transaction deleted.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  function resetAndLoad() {
    state.page = 1;
    load();
  }

  ['type', 'category', 'sort', 'from', 'to', 'min', 'max', 'size'].forEach((key) => {
    els[key].addEventListener('change', () => {
      if (key === 'size') state.size = Number(els.size.value);
      resetAndLoad();
    });
  });

  let timer = null;
  els.search.addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(resetAndLoad, 280);
  });

  document.getElementById('clear-filters').addEventListener('click', () => {
    els.search.value = '';
    els.type.value = '';
    els.category.value = '';
    els.sort.value = 'date:desc';
    els.from.value = '';
    els.to.value = '';
    els.min.value = '';
    els.max.value = '';
    state.size = 25;
    els.size.value = '25';
    resetAndLoad();
  });

  els.prev.addEventListener('click', () => {
    if (state.page > 1) { state.page -= 1; load(); }
  });
  els.next.addEventListener('click', () => {
    if (state.data && state.page < state.data.totalPages) { state.page += 1; load(); }
  });

  document.getElementById('export-btn').addEventListener('click', () => {
    const query = new URLSearchParams(params());
    query.delete('page');
    query.delete('size');
    BB.download('/transactions/export?' + query.toString(), 'billbuddy-transactions.csv')
      .catch((err) => BB.toast(err.message, 'error'));
  });

  await loadCategories();
  await load();
})();
