/* Income / Expenses page controller (shared; body[data-kind] picks the type). */
(async function () {
  'use strict';

  const kind = (document.body.dataset.kind || 'income').toLowerCase();
  const isIncome = kind === 'income';
  const endpoint = isIncome ? '/income' : '/expenses';
  const type = isIncome ? 'INCOME' : 'EXPENSE';
  const singular = isIncome ? 'income' : 'expense';

  const shell = await BB.shell({
    active: kind,
    title: isIncome ? 'Income' : 'Expenses',
    subtitle: isIncome ? 'Money received, by category' : 'Money spent, by category'
  });
  if (!shell) return;

  const state = { page: 1, size: 20, categories: [], methods: [], data: null };

  const els = {
    from: document.getElementById('from'),
    to: document.getElementById('to'),
    category: document.getElementById('category'),
    min: document.getElementById('min'),
    max: document.getElementById('max'),
    search: document.getElementById('search'),
    sort: document.getElementById('sort'),
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats'),
    pageLabel: document.getElementById('page-label'),
    pageNumber: document.getElementById('page-number'),
    prev: document.getElementById('prev'),
    next: document.getElementById('next'),
    filterNote: document.getElementById('filter-note')
  };

  els.from.value = BB.monthStart();
  els.to.value = BB.today();

  const METHODS = [
    ['CASH', 'Cash'], ['UPI', 'UPI'], ['CARD', 'Card'],
    ['DEBIT_CARD', 'Debit card'], ['CREDIT_CARD', 'Credit card'], ['BANK_TRANSFER', 'Bank transfer']
  ];
  const methodLabel = (value) => {
    const found = METHODS.find((m) => m[0] === value);
    return found ? found[1] : (value || '—');
  };

  /* ------------------------------------------------------------------ */
  /* Categories                                                          */
  /* ------------------------------------------------------------------ */

  async function loadCategories() {
    try {
      const data = await BB.api('/categories?type=' + type);
      state.categories = data.categories || [];
      els.category.innerHTML = '<option value="">All categories</option>' +
        state.categories.map((c) => '<option value="' + c.categoryId + '">' + BB.escape(c.name) + '</option>').join('');
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* Data                                                                */
  /* ------------------------------------------------------------------ */

  function query(page) {
    const params = new URLSearchParams();
    if (els.from.value) params.set('from', els.from.value);
    if (els.to.value) params.set('to', els.to.value);
    if (els.category.value) params.set('categoryId', els.category.value);
    if (els.min.value) params.set('minAmount', els.min.value);
    if (els.max.value) params.set('maxAmount', els.max.value);
    if (els.search.value.trim()) params.set('search', els.search.value.trim());
    const sortValue = els.sort.value;
    params.set('sort', sortValue === 'category' ? 'category' : sortValue === 'amount' ? 'amount' : 'date');
    params.set('dir', sortValue === 'category' ? 'asc' : 'desc');
    params.set('page', page || state.page);
    params.set('size', state.size);
    return params.toString();
  }

  async function load() {
    try {
      const data = await BB.api(endpoint + '?' + query());
      state.data = data;
      state.page = data.page;
      state.methods = data.paymentMethods || [];
      renderStats(data);
      renderRows(data);
      renderPagination(data);
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats(data) {
    const totals = data.totals || {};
    const total = Number(totals.total || 0);
    const avg = data.total ? total / data.total : 0;
    els.stats.innerHTML =
      '<div><div class="label">Total ' + (isIncome ? 'income' : 'expenses') + '</div>' +
        '<div class="value ' + (isIncome ? 'amount-pos' : 'amount-neg') + '">' + BB.money(total) + '</div></div>' +
      '<div><div class="label">Entries</div><div class="value">' + (data.total || 0) + '</div></div>' +
      '<div><div class="label">Average entry</div><div class="value">' + BB.money(avg) + '</div></div>' +
      '<div><div class="label">Top category</div><div class="value" style="font-size:13px">' +
        (totals.topCategory
          ? BB.escape(totals.topCategory) + ' · ' + BB.money(totals.topAmount)
          : '—') + '</div></div>';

    els.filterNote.textContent = els.from.value && els.to.value
      ? 'Filtered ' + BB.date(els.from.value) + ' → ' + BB.date(els.to.value)
      : 'All dates';
  }

  function renderRows(data) {
    const rows = data.transactions || [];
    if (!rows.length) {
      els.rows.innerHTML = BB.emptyRow(6, 'No ' + kind + ' records found',
        'Try widening the date range or clearing the filters, then add a new entry.');
      return;
    }
    els.rows.innerHTML = rows.map((t) =>
      '<tr data-id="' + t.transactionId + '" style="cursor:pointer">' +
        '<td class="muted">' + BB.date(t.date) + '</td>' +
        '<td><span class="flex gap-6"><span class="legend-dot" style="background:' + (t.color || '#7C5CFC') + '"></span>' +
          BB.escape(t.category || '—') + '</span></td>' +
        '<td><div class="list-title" style="max-width:340px">' + BB.escape(t.description || '—') + '</div>' +
          (t.notes ? '<div class="list-sub" style="max-width:340px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' +
            BB.escape(t.notes) + '</div>' : '') + '</td>' +
        '<td class="muted">' + methodLabel(t.paymentMethod) + '</td>' +
        '<td class="num ' + (isIncome ? 'amount-pos' : 'amount-neg') + '">' +
          (isIncome ? '+' : '−') + t.formatted + '</td>' +
        '<td><div class="row-actions">' +
          '<button class="btn btn-sm btn-ghost" data-view title="View"><i data-lucide="eye"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-edit title="Edit"><i data-lucide="pencil"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
        '</div></td>' +
      '</tr>').join('');

    els.rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const id = Number(row.dataset.id);
      const record = rows.find((t) => t.transactionId === id);
      row.addEventListener('click', () => openDetail(record));
      row.querySelector('[data-view]').addEventListener('click', (e) => { e.stopPropagation(); openDetail(record); });
      row.querySelector('[data-edit]').addEventListener('click', (e) => { e.stopPropagation(); openForm(record); });
      row.querySelector('[data-delete]').addEventListener('click', (e) => { e.stopPropagation(); remove(record); });
    });
  }

  function renderPagination(data) {
    const from = data.total === 0 ? 0 : (data.page - 1) * data.size + 1;
    const to = Math.min(data.page * data.size, data.total);
    els.pageLabel.textContent = data.total === 0
      ? 'No records'
      : 'Showing ' + from + '–' + to + ' of ' + data.total;
    els.pageNumber.textContent = 'Page ' + data.page + ' of ' + data.totalPages;
    els.prev.disabled = data.page <= 1;
    els.next.disabled = data.page >= data.totalPages;
  }

  /* ------------------------------------------------------------------ */
  /* Add / edit                                                          */
  /* ------------------------------------------------------------------ */

  function openForm(record) {
    if (!state.categories.length) {
      BB.toast('Create a ' + singular + ' category first.', 'warning');
      return;
    }
    const editing = !!record;
    const t = record || {
      categoryId: state.categories[0].categoryId,
      amount: '',
      description: '',
      notes: '',
      paymentMethod: 'UPI',
      date: BB.today()
    };

    const options = state.categories.map((c) =>
      '<option value="' + c.categoryId + '"' + (Number(t.categoryId) === c.categoryId ? ' selected' : '') + '>' +
      BB.escape(c.name) + '</option>').join('');

    const body = document.createElement('div');
    body.innerHTML =
      '<form id="txn-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Amount (₹)</label>' +
          '<input class="input" name="amount" type="number" min="0.01" step="0.01" ' +
            'value="' + BB.escape(t.amount === null || t.amount === undefined ? '' : t.amount) + '" placeholder="0.00" required></div>' +
        '<div class="field"><label>Category</label>' +
          '<select class="select" name="categoryId" required>' + options + '</select></div>' +
        '<div class="field"><label>Date</label>' +
          '<input class="input" name="date" type="date" value="' + BB.escape(t.date || BB.today()) + '" required></div>' +
        '<div class="field span-2"><label>Description</label>' +
          '<input class="input" name="description" maxlength="255" value="' + BB.escape(t.description || '') + '" ' +
            'placeholder="' + (isIncome ? 'Client payment for website' : 'Electricity bill') + '"></div>' +
        '<div class="field"><label>Payment method</label>' +
          '<select class="select" name="paymentMethod">' +
            METHODS.map(([value, label]) =>
              '<option value="' + value + '"' + (t.paymentMethod === value ? ' selected' : '') + '>' + label + '</option>').join('') +
          '</select></div>' +
        '<div class="field"><label>Notes (optional)</label>' +
          '<input class="input" name="notes" value="' + BB.escape(t.notes || '') + '" placeholder="Reference or remark"></div>' +
      '</form>';

    const modal = BB.modal({
      title: editing ? 'Edit ' + singular : 'Add ' + singular,
      subtitle: editing ? 'The ledger and every report update immediately.' : 'Recorded in your private ledger.',
      body
    });

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML =
      '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save>' + (editing ? 'Save changes' : 'Add ' + singular) + '</button>';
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
      if (!payload.categoryId || !payload.amount || payload.amount <= 0) {
        BB.toast('Enter a category and an amount greater than zero.', 'warning');
        return;
      }
      if (!payload.date) {
        BB.toast('Choose a date.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        if (editing) {
          await BB.api('/transactions/' + record.transactionId, { method: 'PUT', body: payload });
          BB.toast(singular.charAt(0).toUpperCase() + singular.slice(1) + ' updated.', 'success');
        } else {
          await BB.api(endpoint, { method: 'POST', body: payload });
          BB.toast(singular.charAt(0).toUpperCase() + singular.slice(1) + ' recorded.', 'success');
        }
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };

    setTimeout(() => body.querySelector('[name="amount"]').focus(), 60);
  }

  /* ------------------------------------------------------------------ */
  /* Detail                                                              */
  /* ------------------------------------------------------------------ */

  function openDetail(t) {
    if (!t) return;
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="flex-between mb-16" style="align-items:flex-start">' +
        '<div><div style="font-size:26px;font-weight:700;letter-spacing:-.035em" class="' +
          (isIncome ? 'amount-pos' : 'amount-neg') + '">' + (isIncome ? '+' : '−') + t.formatted + '</div>' +
          '<div class="muted tiny">' + BB.date(t.date) + '</div></div>' +
        '<span class="badge ' + (isIncome ? 'badge-income' : 'badge-expense') + '">' + type + '</span>' +
      '</div>' +
      '<div class="form-grid">' +
        '<div class="field"><label>Category</label><div class="input" style="display:flex;align-items:center;gap:8px">' +
          '<span class="legend-dot" style="background:' + (t.color || '#7C5CFC') + '"></span>' + BB.escape(t.category || '—') + '</div></div>' +
        '<div class="field"><label>Payment method</label><div class="input">' + methodLabel(t.paymentMethod) + '</div></div>' +
        '<div class="field span-2"><label>Description</label><div class="input">' + BB.escape(t.description || '—') + '</div></div>' +
        '<div class="field span-2"><label>Notes</label><div class="input" style="min-height:60px">' +
          BB.escape(t.notes || 'No notes') + '</div></div>' +
      '</div>' +
      '<div class="tiny muted mt-16">Transaction #' + t.transactionId + '</div>';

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

  async function remove(t) {
    const ok = await BB.confirm({
      title: 'Delete this ' + singular + '?',
      message: 'This removes ' + t.formatted + ' (' + (t.category || '') + ') from your ledger. Reports will recalculate.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/transactions/' + t.transactionId, { method: 'DELETE' });
      BB.toast('Deleted.', 'success');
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

  ['from', 'to', 'category', 'min', 'max', 'sort'].forEach((key) => {
    els[key].addEventListener('change', resetAndLoad);
  });

  let timer = null;
  els.search.addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(resetAndLoad, 280);
  });

  document.getElementById('clear-filters').addEventListener('click', () => {
    els.from.value = BB.monthStart();
    els.to.value = BB.today();
    els.category.value = '';
    els.min.value = '';
    els.max.value = '';
    els.search.value = '';
    els.sort.value = 'date';
    resetAndLoad();
  });

  document.getElementById('add-btn').addEventListener('click', () => openForm(null));
  document.getElementById('export-btn').addEventListener('click', () => {
    const params = new URLSearchParams(query());
    params.delete('page');
    params.delete('size');
    params.set('type', type);
    BB.download('/transactions/export?' + params.toString(), 'billbuddy-' + kind + '.csv')
      .catch((err) => BB.toast(err.message, 'error'));
  });

  els.prev.addEventListener('click', () => {
    if (state.page > 1) { state.page -= 1; load(); }
  });
  els.next.addEventListener('click', () => {
    if (state.data && state.page < state.data.totalPages) { state.page += 1; load(); }
  });

  await loadCategories();
  await load();
  if (BB.qs('new')) openForm(null);
})();
