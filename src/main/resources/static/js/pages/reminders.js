/* Reminder / notification centre controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'reminders',
    title: 'Reminders',
    subtitle: 'Your notification centre'
  });
  if (!shell) return;

  const state = { reminders: [], unread: 0, filter: 'ALL', limit: 100 };

  const els = {
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats')
  };

  const TYPE_META = {
    INVOICE_DUE: { icon: 'file-clock', color: '#F59E0B', group: 'INVOICE' },
    INVOICE_OVERDUE: { icon: 'alert-triangle', color: '#F87171', group: 'INVOICE' },
    BILL_DUE: { icon: 'repeat', color: '#7C5CFC', group: 'BILL' },
    PAYMENT: { icon: 'banknote', color: '#22C55E', group: 'PAYMENT' }
  };

  function meta(type) {
    return TYPE_META[type] || { icon: 'bell', color: '#7C5CFC', group: 'BILL' };
  }

  async function load() {
    try {
      const data = await BB.api('/reminders?limit=' + state.limit);
      state.reminders = data.reminders || [];
      state.unread = data.unread || 0;
      renderStats();
      renderRows();
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats() {
    const invoiceAlerts = state.reminders.filter((r) => meta(r.type).group === 'INVOICE').length;
    const billAlerts = state.reminders.filter((r) => meta(r.type).group === 'BILL').length;
    els.stats.innerHTML =
      '<div><div class="label">Reminders</div><div class="value">' + state.reminders.length + '</div></div>' +
      '<div><div class="label">Unread</div><div class="value ' + (state.unread ? 'amount-neg' : '') + '">' +
        state.unread + '</div></div>' +
      '<div><div class="label">Invoice alerts</div><div class="value">' + invoiceAlerts + '</div></div>' +
      '<div><div class="label">Bill alerts</div><div class="value">' + billAlerts + '</div></div>';
  }

  function filtered() {
    if (state.filter === 'ALL') return state.reminders;
    if (state.filter === 'UNREAD') return state.reminders.filter((r) => !r.read);
    return state.reminders.filter((r) => meta(r.type).group === state.filter);
  }

  function renderRows() {
    const rows = filtered();
    if (!rows.length) {
      els.rows.innerHTML = '<div class="empty-state">' +
        '<div class="empty-icon"><i data-lucide="bell-off"></i></div>' +
        '<div class="empty-title">' + (state.filter === 'UNREAD' ? 'Nothing unread' : 'No reminders here') + '</div>' +
        '<div class="empty-sub">Run a scan to generate reminders from overdue and upcoming invoices and bills.</div>' +
        '</div>';
      BB.icons(els.rows);
      return;
    }

    els.rows.innerHTML = rows.map((r) => {
      const m = meta(r.type);
      return '<div class="list-row' + (r.read ? '' : ' reminder-unread') + '" data-id="' + r.reminderId + '"' +
        ' style="padding:12px;border-radius:10px;' +
        (r.read ? '' : 'background:rgba(124,92,252,.06);border-left:2px solid var(--primary);') +
        'cursor:' + (r.link ? 'pointer' : 'default') + '">' +
        '<span class="kpi-icon" style="background:' + BB.hexToRgba(m.color, .13) + ';flex:0 0 auto">' +
          '<i data-lucide="' + m.icon + '" style="color:' + m.color + '"></i></span>' +
        '<div class="grow" style="min-width:0">' +
          '<div class="flex gap-6" style="min-width:0">' +
            '<span class="list-title">' + BB.escape(r.title || 'Reminder') + '</span>' +
            (r.read ? '' : '<span class="legend-dot" style="background:var(--primary)" title="Unread"></span>') +
          '</div>' +
          '<div class="list-sub">' + BB.escape(r.message || '') + '</div>' +
          '<div class="tiny muted" style="margin-top:3px">' +
            BB.escape(r.prettyDate || BB.date(r.date) || '') +
            (r.amount ? ' · ' + (r.amountFormatted || BB.money(r.amount)) : '') +
            (r.invoiceId ? ' · Invoice #' + r.invoiceId : '') +
            (r.billId ? ' · Bill #' + r.billId : '') +
          '</div>' +
        '</div>' +
        '<div class="flex gap-6" style="flex:0 0 auto">' +
          (r.read ? '' : '<button class="btn btn-sm btn-ghost" data-read title="Mark read"><i data-lucide="check"></i></button>') +
          (r.link ? '<button class="btn btn-sm btn-ghost" data-open title="Open"><i data-lucide="arrow-right"></i></button>' : '') +
          '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
        '</div>' +
      '</div>';
    }).join('');

    els.rows.querySelectorAll('[data-id]').forEach((row) => {
      const reminder = rows.find((r) => r.reminderId === Number(row.dataset.id));
      row.addEventListener('click', (e) => {
        if (e.target.closest('button')) return;
        open(reminder);
      });
      const read = row.querySelector('[data-read]');
      if (read) read.addEventListener('click', (e) => { e.stopPropagation(); markRead(reminder); });
      const openBtn = row.querySelector('[data-open]');
      if (openBtn) openBtn.addEventListener('click', (e) => { e.stopPropagation(); open(reminder); });
      row.querySelector('[data-delete]').addEventListener('click', (e) => { e.stopPropagation(); remove(reminder); });
    });
    BB.icons(els.rows);
  }

  /* ------------------------------------------------------------------ */
  /* Actions                                                             */
  /* ------------------------------------------------------------------ */

  async function markRead(reminder) {
    try {
      const res = await BB.api('/reminders/' + reminder.reminderId + '/read', { method: 'POST' });
      reminder.read = true;
      state.unread = res.unread;
      renderStats();
      renderRows();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  async function open(reminder) {
    if (!reminder.read) {
      try {
        await BB.api('/reminders/' + reminder.reminderId + '/read', { method: 'POST' });
      } catch (err) { /* non-blocking */ }
    }
    if (reminder.link) window.location.href = reminder.link;
    else load();
  }

  async function remove(reminder) {
    const ok = await BB.confirm({
      title: 'Delete reminder?',
      message: 'Remove "' + (reminder.title || 'this reminder') + '" from the notification centre.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      const res = await BB.api('/reminders/' + reminder.reminderId, { method: 'DELETE' });
      state.unread = res.unread;
      BB.toast('Reminder deleted.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function openAdd() {
    const body = document.createElement('div');
    body.innerHTML =
      '<form id="reminder-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Title</label>' +
          '<input class="input" name="title" maxlength="120" placeholder="Call the accountant" required></div>' +
        '<div class="field span-2"><label>Message</label>' +
          '<textarea class="textarea" name="message" maxlength="500" placeholder="What should this remind you about?"></textarea></div>' +
        '<div class="field"><label>Date</label>' +
          '<input class="input" name="date" type="date" value="' + BB.today() + '"></div>' +
        '<div class="field"><label>Link (optional)</label>' +
          '<select class="select" name="link">' +
            '<option value="">None</option>' +
            '<option value="/invoices.html">Invoices</option>' +
            '<option value="/payments.html">Payments</option>' +
            '<option value="/recurring-bills.html">Recurring bills</option>' +
            '<option value="/reports.html">Reports</option>' +
          '</select></div>' +
      '</form>';

    const modal = BB.modal({ title: 'Add reminder', subtitle: 'Manual reminders stay until you delete them.', body });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save><i data-lucide="bell-plus"></i> Add reminder</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const form = body.querySelector('form');
      const payload = {
        title: form.title.value.trim(),
        message: form.message.value.trim(),
        date: form.date.value || BB.today(),
        link: form.link.value || null
      };
      if (!payload.title) {
        BB.toast('Give the reminder a title.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        await BB.api('/reminders', { method: 'POST', body: payload });
        BB.toast('Reminder added.', 'success');
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };
    BB.icons(body);
    setTimeout(() => body.querySelector('[name="title"]').focus(), 60);
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.getElementById('add-btn').addEventListener('click', openAdd);

  document.getElementById('scan-btn').addEventListener('click', async (e) => {
    const btn = e.currentTarget;
    btn.disabled = true;
    try {
      const res = await BB.api('/reminders/scan', { method: 'POST' });
      BB.toast(res.message || 'Scan complete.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    } finally {
      btn.disabled = false;
    }
  });

  document.getElementById('read-all-btn').addEventListener('click', async () => {
    try {
      const res = await BB.api('/reminders/read-all', { method: 'POST' });
      BB.toast(res.updated + ' reminder' + (res.updated === 1 ? '' : 's') + ' marked as read.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  });

  document.querySelectorAll('[data-filter]').forEach((tab) => {
    tab.addEventListener('click', () => {
      document.querySelectorAll('[data-filter]').forEach((t) => t.classList.remove('active'));
      tab.classList.add('active');
      state.filter = tab.dataset.filter;
      renderRows();
      BB.icons();
    });
  });

  await load();
})();
