/* Recurring bills page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'recurring-bills',
    title: 'Recurring bills',
    subtitle: 'Never miss a fixed payment'
  });
  if (!shell) return;

  const METHODS = [['CASH', 'Cash'], ['UPI', 'UPI'], ['CARD', 'Card'], ['DEBIT_CARD', 'Debit card'],
    ['CREDIT_CARD', 'Credit card'], ['BANK_TRANSFER', 'Bank transfer'], ['AUTO_DEBIT', 'Auto debit']];
  const methodLabel = (value) => (METHODS.find((m) => m[0] === value) || ['', value || '—'])[1];

  const state = { bills: [], suggestions: [], filter: 'ALL' };

  const els = {
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats')
  };

  async function load() {
    try {
      const data = await BB.api('/recurring-bills');
      state.bills = data.bills || [];
      state.suggestions = data.suggestions || [];
      renderStats(data);
      renderRows();
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats(data) {
    const active = state.bills.filter((b) => b.status === 'ACTIVE');
    const paused = state.bills.filter((b) => b.status === 'PAUSED');
    const dueSoon = active.filter((b) => b.daysUntilDue !== null && b.daysUntilDue <= 7);
    els.stats.innerHTML =
      '<div><div class="label">Active bills</div><div class="value">' + active.length + '</div></div>' +
      '<div><div class="label">Monthly commitment</div><div class="value">' +
        BB.money(data.monthlyRecurring) + '</div></div>' +
      '<div><div class="label">Due within 7 days</div><div class="value ' +
        (dueSoon.length ? 'amount-neg' : '') + '">' + dueSoon.length + '</div></div>' +
      '<div><div class="label">Paused</div><div class="value">' + paused.length + '</div></div>';
  }

  function filtered() {
    if (state.filter === 'ALL') return state.bills;
    if (state.filter === 'DUE') {
      return state.bills.filter((b) => b.status === 'ACTIVE' &&
        b.daysUntilDue !== null && b.daysUntilDue <= 7);
    }
    return state.bills.filter((b) => b.status === state.filter);
  }

  function renderRows() {
    const bills = filtered();
    if (!bills.length) {
      els.rows.innerHTML = BB.emptyRow(7, 'No recurring bills here',
        'Add rent, internet, subscriptions or any fixed payment to automate reminders.');
      return;
    }
    els.rows.innerHTML = bills.map((b) => {
      const due = b.daysUntilDue;
      const dueLabel = due === null ? '—'
        : due < 0 ? Math.abs(due) + ' day' + (Math.abs(due) === 1 ? '' : 's') + ' overdue'
        : due === 0 ? 'Due today'
        : 'In ' + due + ' day' + (due === 1 ? '' : 's');
      const dueClass = due !== null && due < 0 ? 'amount-neg' : due !== null && due <= 7 ? 'amount-warn' : 'muted';
      const active = b.status === 'ACTIVE';
      return '<tr data-id="' + b.billId + '">' +
        '<td><div class="list-title">' + BB.escape(b.billName) + '</div>' +
          (b.notes ? '<div class="list-sub" style="max-width:280px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' +
            BB.escape(b.notes) + '</div>' : '') + '</td>' +
        '<td class="muted">' + BB.escape(b.category || '—') + '</td>' +
        '<td class="num">' + b.formatted + '</td>' +
        '<td><span class="badge badge-draft">' + BB.escape(b.frequency) + '</span></td>' +
        '<td><div>' + BB.escape(b.prettyDueDate || '—') + '</div>' +
          '<div class="list-sub ' + dueClass + '">' + dueLabel + '</div></td>' +
        '<td><span class="badge ' + (active ? 'badge-active' : 'badge-paused') + '">' +
          BB.statusLabel(b.status) + '</span></td>' +
        '<td><div class="row-actions">' +
          (active && b.status !== 'CANCELLED'
            ? '<button class="btn btn-sm btn-ghost" data-pay title="Mark paid"><i data-lucide="check-circle-2"></i></button>' : '') +
          (active
            ? '<button class="btn btn-sm btn-ghost" data-pause title="Pause"><i data-lucide="pause"></i></button>'
            : '<button class="btn btn-sm btn-ghost" data-resume title="Resume"><i data-lucide="play"></i></button>') +
          '<button class="btn btn-sm btn-ghost" data-edit title="Edit"><i data-lucide="pencil"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
        '</div></td>' +
      '</tr>';
    }).join('');

    els.rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const bill = state.bills.find((b) => b.billId === Number(row.dataset.id));
      const pay = row.querySelector('[data-pay]');
      if (pay) pay.addEventListener('click', () => openPaid(bill));
      const pause = row.querySelector('[data-pause]');
      if (pause) pause.addEventListener('click', () => setStatus(bill, 'pause'));
      const resume = row.querySelector('[data-resume]');
      if (resume) resume.addEventListener('click', () => setStatus(bill, 'resume'));
      row.querySelector('[data-edit]').addEventListener('click', () => openForm(bill));
      row.querySelector('[data-delete]').addEventListener('click', () => remove(bill));
    });
  }

  /* ------------------------------------------------------------------ */
  /* Create / edit                                                       */
  /* ------------------------------------------------------------------ */

  async function openForm(bill) {
    const editing = !!bill;
    const b = bill || {
      billName: '', category: '', amount: '', frequency: 'MONTHLY',
      dueDate: BB.today(), paymentMethod: 'UPI', autoGenerate: true, notes: '', status: 'ACTIVE'
    };

    // Prefer the names actually used in the ledger, then fall back to suggestions.
    let categoryNames = state.suggestions.slice();
    if (!categoryNames.length) {
      try {
        const cats = await BB.api('/categories?type=EXPENSE');
        categoryNames = (cats.categories || []).map((c) => c.name);
      } catch (err) { /* suggestions are optional */ }
    }
    if (b.category && !categoryNames.includes(b.category)) categoryNames.unshift(b.category);

    const body = document.createElement('div');
    body.innerHTML =
      '<form id="bill-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Bill name</label>' +
          '<input class="input" name="billName" maxlength="100" value="' + BB.escape(b.billName) +
            '" placeholder="Home internet" required></div>' +
        '<div class="field"><label>Category</label>' +
          '<input class="input" name="category" list="bill-categories" value="' + BB.escape(b.category || '') +
            '" placeholder="Utilities">' +
          '<datalist id="bill-categories">' +
            categoryNames.map((n) => '<option value="' + BB.escape(n) + '"></option>').join('') +
          '</datalist></div>' +
        '<div class="field"><label>Amount (₹)</label>' +
          '<input class="input" name="amount" type="number" min="0.01" step="0.01" value="' +
            BB.escape(b.amount === '' ? '' : Number(b.amount)) + '" required></div>' +
        '<div class="field"><label>Frequency</label><select class="select" name="frequency">' +
          ['WEEKLY', 'MONTHLY', 'YEARLY'].map((f) =>
            '<option value="' + f + '"' + (b.frequency === f ? ' selected' : '') + '>' +
            f.charAt(0) + f.slice(1).toLowerCase() + '</option>').join('') +
        '</select></div>' +
        '<div class="field"><label>Next due date</label>' +
          '<input class="input" name="nextDueDate" type="date" value="' + BB.escape(b.dueDate || BB.today()) + '"></div>' +
        '<div class="field span-2"><label>Payment method</label><select class="select" name="paymentMethod">' +
          METHODS.map(([v, l]) => '<option value="' + v + '"' +
            (b.paymentMethod === v ? ' selected' : '') + '>' + l + '</option>').join('') +
        '</select></div>' +
        '<div class="field span-2"><label class="switch" style="color:var(--text)">' +
          '<input type="checkbox" name="autoGenerate"' + (b.autoGenerate !== false ? ' checked' : '') + '>' +
          '<span class="switch-track"></span><span>Create reminders automatically</span></label></div>' +
        '<div class="field span-2"><label>Notes</label>' +
          '<input class="input" name="notes" value="' + BB.escape(b.notes || '') + '" placeholder="Account number, plan…"></div>' +
      '</form>';

    const modal = BB.modal({
      title: editing ? 'Edit recurring bill' : 'Add recurring bill',
      subtitle: editing ? 'Changing the frequency also changes the next due date logic.'
        : 'BillBuddy advances the next due date every time you mark it paid.',
      body
    });
    BB.icons(body);

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save>' + (editing ? 'Save changes' : 'Add bill') + '</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const form = body.querySelector('form');
      const payload = {
        billName: form.billName.value.trim(),
        category: form.category.value.trim(),
        amount: Number(form.amount.value),
        frequency: form.frequency.value,
        nextDueDate: form.nextDueDate.value,
        paymentMethod: form.paymentMethod.value,
        autoGenerate: form.autoGenerate.checked,
        notes: form.notes.value.trim(),
        status: editing ? bill.status : 'ACTIVE'
      };
      if (!payload.billName) {
        BB.toast('Give the bill a name.', 'warning');
        return;
      }
      if (!payload.amount || payload.amount <= 0) {
        BB.toast('Enter an amount greater than zero.', 'warning');
        return;
      }
      if (!payload.nextDueDate) {
        BB.toast('Choose the next due date.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        if (editing) {
          await BB.api('/recurring-bills/' + bill.billId, { method: 'PUT', body: payload });
          BB.toast('Recurring bill updated.', 'success');
        } else {
          await BB.api('/recurring-bills', { method: 'POST', body: payload });
          BB.toast('Recurring bill added.', 'success');
        }
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };

    setTimeout(() => body.querySelector('[name="billName"]').focus(), 60);
  }

  /* ------------------------------------------------------------------ */
  /* Mark paid / pause / resumes                                         */
  /* ------------------------------------------------------------------ */

  function openPaid(bill) {
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="card tight mb-16" style="background:var(--card-2)">' +
        '<div class="flex-between"><div><div class="card-title">' + BB.escape(bill.billName) + '</div>' +
          '<div class="card-sub">' + BB.escape(bill.frequency) + ' · ' + methodLabel(bill.paymentMethod) + '</div></div>' +
          '<div class="mono" style="font-size:18px;font-weight:700">' + bill.formatted + '</div></div>' +
      '</div>' +
      '<form id="paid-form" class="form-grid">' +
        '<div class="field span-2"><label>Paid on</label>' +
          '<input class="input" type="date" name="paidDate" value="' + BB.today() + '"></div>' +
        '<div class="field span-2 tiny muted">The next due date will move forward automatically by one ' +
          bill.frequency.toLowerCase().replace('ly', '') + ' period.</div>' +
      '</form>';

    const modal = BB.modal({
      title: 'Mark bill as paid',
      subtitle: 'This does not create a ledger expense — record that separately if you track it.',
      body
    });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save><i data-lucide="check"></i> Mark paid</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const paidDate = body.querySelector('[name="paidDate"]').value;
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        const result = await BB.api('/recurring-bills/' + bill.billId + '/pay', {
          method: 'POST',
          body: { paidDate: paidDate || null }
        });
        BB.toast(result.message || 'Marked as paid.', 'success');
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };
  }

  async function setStatus(bill, action) {
    try {
      await BB.api('/recurring-bills/' + bill.billId + '/' + action, { method: 'POST' });
      BB.toast(action === 'pause' ? 'Bill paused.' : 'Bill resumed.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  async function remove(bill) {
    const ok = await BB.confirm({
      title: 'Delete recurring bill?',
      message: 'Delete "' + bill.billName + '"? Existing reminders stay in your notification centre.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/recurring-bills/' + bill.billId, { method: 'DELETE' });
      BB.toast('Recurring bill deleted.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.getElementById('new-btn').addEventListener('click', () => openForm(null));
  document.getElementById('refresh').addEventListener('click', load);
  document.querySelectorAll('[data-filter]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-filter]').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      state.filter = btn.dataset.filter;
      renderRows();
      BB.icons();
    });
  });

  await load();
  if (BB.qs('new')) openForm(null);
  if (BB.qs('bill')) {
    const bill = state.bills.find((b) => b.billId === Number(BB.qs('bill')));
    if (bill) openForm(bill);
  }
})();
