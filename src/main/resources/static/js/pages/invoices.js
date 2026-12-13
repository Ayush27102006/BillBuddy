/* Invoices page controller: builder, preview, PDF, print and payments. */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'invoices',
    title: 'Invoices',
    subtitle: 'Bill customers and track what is still owed'
  });
  if (!shell) return;

  const METHODS = [['CASH', 'Cash'], ['UPI', 'UPI'], ['CARD', 'Card'], ['DEBIT_CARD', 'Debit card'],
    ['CREDIT_CARD', 'Credit card'], ['BANK_TRANSFER', 'Bank transfer']];
  const methodLabel = (value) => (METHODS.find((m) => m[0] === value) || ['', value || '—'])[1];

  const state = { status: '', customers: [], invoices: [], detailId: null };

  const els = {
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats'),
    search: document.getElementById('search'),
    customer: document.getElementById('customer'),
    from: document.getElementById('from'),
    to: document.getElementById('to'),
    countLabel: document.getElementById('count-label')
  };

  /* ------------------------------------------------------------------ */
  /* Helpers                                                             */
  /* ------------------------------------------------------------------ */

  function company() {
    const u = BB.user || {};
    return {
      name: u.businessName || u.name || 'BillBuddy',
      address: u.businessAddress || u.address || '',
      phone: u.businessPhone || u.phone || '',
      email: u.businessEmail || u.email || '',
      gst: u.gstNumber || ''
    };
  }

  function addDays(iso, days) {
    const d = new Date(iso + 'T00:00:00');
    d.setDate(d.getDate() + days);
    return d.toISOString().slice(0, 10);
  }

  function invoiceStatusBadge(status) {
    return '<span class="badge ' + BB.statusClass(status) + '">' + BB.statusLabel(status) + '</span>';
  }

  const STATUS_COLORS = {
    DRAFT: '#64748B', UNPAID: '#F59E0B', PARTIALLY_PAID: '#3B82F6',
    PAID: '#22C55E', OVERDUE: '#F87171', CANCELLED: '#94A3B8'
  };

  /* ------------------------------------------------------------------ */
  /* Data                                                                */
  /* ------------------------------------------------------------------ */

  async function loadCustomers() {
    try {
      const data = await BB.api('/customers');
      state.customers = data.customers || [];
      els.customer.innerHTML = '<option value="">All customers</option>' +
        state.customers.map((c) => '<option value="' + c.customerId + '">' +
          BB.escape(c.name) + '</option>').join('');
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  async function load() {
    const query = new URLSearchParams();
    if (state.status) query.set('status', state.status);
    if (els.customer.value) query.set('customerId', els.customer.value);
    if (els.search.value.trim()) query.set('search', els.search.value.trim());
    if (els.from.value) query.set('from', els.from.value);
    if (els.to.value) query.set('to', els.to.value);
    try {
      const data = await BB.api('/invoices?' + query.toString());
      state.invoices = data.invoices || [];
      renderStats(data);
      renderRows();
      els.countLabel.textContent = state.invoices.length + ' invoice' + (state.invoices.length === 1 ? '' : 's');
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats(data) {
    const received = state.invoices.reduce((sum, inv) => sum + Number(inv.amountPaid || 0), 0);
    const overdue = state.invoices.filter((inv) => inv.status === 'OVERDUE');
    const overdueValue = overdue.reduce((sum, inv) => sum + Number(inv.outstanding || 0), 0);
    els.stats.innerHTML =
      '<div><div class="label">Invoiced</div><div class="value">' + BB.money(data.totalValue) + '</div></div>' +
      '<div><div class="label">Received</div><div class="value amount-pos">' + BB.money(received) + '</div></div>' +
      '<div><div class="label">Outstanding</div><div class="value amount-neg">' + BB.money(data.outstanding) + '</div></div>' +
      '<div><div class="label">Overdue</div><div class="value ' + (overdue.length ? 'amount-neg' : '') + '">' +
        overdue.length + (overdue.length ? ' · ' + BB.money(overdueValue) : '') + '</div></div>';
  }

  function renderRows() {
    if (!state.invoices.length) {
      els.rows.innerHTML = BB.emptyRow(8, 'No invoices found',
        'Create your first invoice, or clear the filters to see the full list.');
      return;
    }
    els.rows.innerHTML = state.invoices.map((inv) => {
      const canPay = Number(inv.outstanding) > 0 && !['DRAFT', 'CANCELLED'].includes(inv.status);
      return '<tr data-id="' + inv.invoiceId + '" style="cursor:pointer">' +
        '<td><span class="mono" style="font-size:12.5px;font-weight:600">' + BB.escape(inv.invoiceNumber) + '</span></td>' +
        '<td><div class="list-title">' + BB.escape(inv.customer || '—') + '</div>' +
          '<div class="list-sub">' + BB.escape(inv.customerEmail || '') + '</div></td>' +
        '<td class="muted">' + BB.date(inv.invoiceDate) + '</td>' +
        '<td class="muted' + (inv.overdue ? ' amount-neg' : '') + '">' + BB.date(inv.dueDate) + '</td>' +
        '<td>' + invoiceStatusBadge(inv.status) + '</td>' +
        '<td class="num">' + inv.formatted + '</td>' +
        '<td class="num ' + (Number(inv.outstanding) > 0 ? 'amount-neg' : 'muted') + '">' + inv.outstandingFormatted + '</td>' +
        '<td><div class="row-actions">' +
          '<button class="btn btn-sm btn-ghost" data-view title="Preview"><i data-lucide="eye"></i></button>' +
          (canPay ? '<button class="btn btn-sm btn-ghost" data-pay title="Record payment"><i data-lucide="credit-card"></i></button>' : '') +
          '<button class="btn btn-sm btn-ghost" data-pdf title="Download PDF"><i data-lucide="download"></i></button>' +
        '</div></td>' +
      '</tr>';
    }).join('');

    els.rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const id = Number(row.dataset.id);
      row.addEventListener('click', () => openDetail(id));
      row.querySelector('[data-view]').addEventListener('click', (e) => { e.stopPropagation(); openDetail(id); });
      const pay = row.querySelector('[data-pay]');
      if (pay) pay.addEventListener('click', (e) => { e.stopPropagation(); openPaymentById(id); });
      row.querySelector('[data-pdf]').addEventListener('click', (e) => { e.stopPropagation(); downloadPdfById(id); });
    });
  }

  /* ------------------------------------------------------------------ */
  /* Invoice form                                                        */
  /* ------------------------------------------------------------------ */

  async function openForm(existing) {
    if (!state.customers.length) {
      BB.toast('Add a customer before creating an invoice.', 'warning');
      window.location.href = '/customers.html?new=1';
      return;
    }

    let nextNumber = existing ? existing.invoiceNumber : '';
    if (!existing) {
      try {
        const next = await BB.api('/invoices/next-number?prefix=' +
          encodeURIComponent(BB.user.invoicePrefix || 'INV'));
        nextNumber = next.invoiceNumber;
      } catch (err) {
        nextNumber = 'INV-0001';
      }
    }

    let items = existing && existing.items
      ? existing.items.map((it) => ({
          itemName: it.itemName,
          quantity: Number(it.quantity),
          unitPrice: Number(it.unitPrice)
        }))
      : [{ itemName: '', quantity: 1, unitPrice: '' }];
    let discount = existing ? Number(existing.discount || 0) : 0;
    let gstPercent = existing ? Number(existing.gstPercent || 0) : 0;

    const body = document.createElement('div');
    body.innerHTML =
      '<form id="invoice-form" novalidate>' +
        '<div class="flex-between mb-16 wrap gap-10">' +
          '<div class="flex gap-10">' +
            '<span class="badge badge-draft">' + BB.escape(nextNumber) + '</span>' +
            '<span class="tiny muted">Number is assigned automatically</span>' +
          '</div>' +
          '<div class="tiny muted">GST is calculated on the discounted subtotal</div>' +
        '</div>' +
        '<div class="form-grid" style="grid-template-columns:repeat(4,minmax(0,1fr))">' +
          '<div class="field"><label>Customer</label><select class="select" name="customerId">' +
            state.customers.map((c) => '<option value="' + c.customerId + '"' +
              (existing && existing.customerId === c.customerId ? ' selected' : '') + '>' +
              BB.escape(c.name) + '</option>').join('') +
          '</select></div>' +
          '<div class="field"><label>Invoice date</label>' +
            '<input class="input" type="date" name="invoiceDate" value="' +
              (existing ? existing.invoiceDate : BB.today()) + '" required></div>' +
          '<div class="field"><label>Due date</label>' +
            '<input class="input" type="date" name="dueDate" value="' +
              (existing ? existing.dueDate : addDays(BB.today(), 14)) + '" required></div>' +
          (existing
            ? '<div class="field"><label>Status</label><div class="input flex">' + invoiceStatusBadge(existing.status) + '</div></div>'
            : '<div class="field"><label>Create as</label><select class="select" name="status">' +
                '<option value="UNPAID">Unpaid (ready to send)</option>' +
                '<option value="DRAFT">Draft</option></select></div>') +
        '</div>' +

        '<div class="flex-between mt-24 mb-16">' +
          '<div><div class="card-title">Line items</div>' +
          '<div class="card-sub">Description, quantity and unit price</div></div>' +
          '<button type="button" class="btn btn-sm" data-add-row><i data-lucide="plus"></i> Add item</button>' +
        '</div>' +
        '<div class="flex gap-6 tiny muted" style="padding:0 2px 6px">' +
          '<span style="flex:1">Description</span><span style="width:72px">Qty</span>' +
          '<span style="width:110px">Unit price</span><span style="width:104px;text-align:right">Amount</span>' +
          '<span style="width:32px"></span>' +
        '</div>' +
        '<div id="item-rows"></div>' +

        '<div class="form-grid mt-24" style="grid-template-columns:1fr 1fr 1.4fr">' +
          '<div class="field"><label>Discount (₹)</label>' +
            '<input class="input" type="number" min="0" step="0.01" name="discount" value="' +
              (discount || '') + '" placeholder="0.00"></div>' +
          '<div class="field"><label>GST (%)</label>' +
            '<input class="input" type="number" min="0" max="100" step="0.01" name="gst" value="' +
              (gstPercent || '') + '" placeholder="0"></div>' +
          '<div class="field"><label>Notes / terms</label>' +
            '<input class="input" name="notes" value="' +
              BB.escape(existing && existing.notes ? existing.notes : '') +
              '" placeholder="Thank you for your business."></div>' +
        '</div>' +

        '<div id="totals-box" class="mt-16"></div>' +
      '</form>';

    const modal = BB.modal({
      title: existing ? 'Edit ' + existing.invoiceNumber : 'New invoice',
      subtitle: existing ? 'Edits are blocked once a payment is recorded.' : 'Nothing is saved until you click Save.',
      size: 'xwide',
      body
    });
    BB.icons(body);

    const form = body.querySelector('form');
    const rowsWrap = body.querySelector('#item-rows');
    const totalsBox = body.querySelector('#totals-box');

    function calc() {
      const subtotal = items.reduce((sum, it) =>
        sum + (Number(it.quantity || 0) * Number(it.unitPrice || 0)), 0);
      const disc = Math.min(Number(discount || 0), subtotal);
      const taxable = Math.max(0, subtotal - disc);
      const gst = taxable * Number(gstPercent || 0) / 100;
      return { subtotal, discount: disc, taxable, gst, total: taxable + gst };
    }

    function renderItems() {
      rowsWrap.innerHTML = items.map((it, i) => {
        const amount = Number(it.quantity || 0) * Number(it.unitPrice || 0);
        return '<div class="invoice-item-row" data-row="' + i + '" style="margin-bottom:8px">' +
          '<input class="input" data-field="itemName" maxlength="120" placeholder="Website design" value="' +
            BB.escape(it.itemName) + '">' +
          '<input class="input" data-field="quantity" type="number" min="1" step="1" value="' +
            (it.quantity || 1) + '" aria-label="Quantity">' +
          '<input class="input" data-field="unitPrice" type="number" min="0.01" step="0.01" placeholder="0.00" value="' +
            (it.unitPrice === '' ? '' : it.unitPrice) + '" data-col="price" aria-label="Unit price">' +
          '<div class="mono tiny" data-subtotal style="text-align:right">' + BB.money(amount) + '</div>' +
          '<button type="button" class="btn btn-sm btn-ghost" data-remove aria-label="Remove item"' +
            (items.length === 1 ? ' disabled' : '') + '><i data-lucide="x"></i></button>' +
        '</div>';
      }).join('');
      BB.icons(rowsWrap);

      rowsWrap.querySelectorAll('[data-row]').forEach((row) => {
        const index = Number(row.dataset.row);
        row.querySelectorAll('[data-field]').forEach((input) => {
          input.addEventListener('input', () => {
            const field = input.dataset.field;
            items[index][field] = field === 'itemName' ? input.value : Number(input.value);
            const amount = Number(items[index].quantity || 0) * Number(items[index].unitPrice || 0);
            row.querySelector('[data-subtotal]').textContent = BB.money(amount);
            renderTotals();
          });
        });
        row.querySelector('[data-remove]').addEventListener('click', () => {
          items.splice(index, 1);
          renderItems();
          renderTotals();
        });
      });
      renderTotals();
    }

    function renderTotals() {
      const t = calc();
      totalsBox.innerHTML =
        '<div class="card tight" style="background:var(--card-2);display:flex;justify-content:flex-end">' +
          '<div style="width:300px">' +
            '<div class="flex-between tiny" style="padding:4px 0"><span class="muted">Subtotal</span>' +
              '<span class="mono">' + BB.money(t.subtotal) + '</span></div>' +
            '<div class="flex-between tiny" style="padding:4px 0"><span class="muted">Discount</span>' +
              '<span class="mono">− ' + BB.money(t.discount) + '</span></div>' +
            '<div class="flex-between tiny" style="padding:4px 0"><span class="muted">GST (' +
              Number(gstPercent || 0).toFixed(2) + '%)</span><span class="mono">' + BB.money(t.gst) + '</span></div>' +
            '<div class="flex-between" style="padding:10px 0 2px;border-top:1px solid var(--border);margin-top:6px">' +
              '<span style="font-weight:650">Total</span>' +
              '<span class="mono" style="font-size:18px;font-weight:700">' + BB.money(t.total) + '</span></div>' +
          '</div>' +
        '</div>';
    }

    body.querySelector('[data-add-row]').addEventListener('click', () => {
      items.push({ itemName: '', quantity: 1, unitPrice: '' });
      renderItems();
    });
    form.discount.addEventListener('input', () => { discount = Number(form.discount.value || 0); renderTotals(); });
    form.gst.addEventListener('input', () => { gstPercent = Number(form.gst.value || 0); renderTotals(); });

    renderItems();

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML =
      '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save><i data-lucide="check"></i> ' +
        (existing ? 'Save changes' : 'Save invoice') + '</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const cleaned = items
        .map((it) => ({
          itemName: String(it.itemName || '').trim(),
          quantity: Number(it.quantity || 0),
          unitPrice: Number(it.unitPrice || 0)
        }))
        .filter((it) => it.itemName || it.unitPrice);
      if (!cleaned.length) {
        BB.toast('Add at least one line item.', 'warning');
        return;
      }
      if (cleaned.some((it) => !it.itemName)) {
        BB.toast('Every line item needs a description.', 'warning');
        return;
      }
      if (cleaned.some((it) => it.quantity < 1)) {
        BB.toast('Quantity must be at least 1.', 'warning');
        return;
      }
      if (cleaned.some((it) => it.unitPrice <= 0)) {
        BB.toast('Unit price must be greater than zero.', 'warning');
        return;
      }
      if (!form.invoiceDate.value || !form.dueDate.value) {
        BB.toast('Choose an invoice date and a due date.', 'warning');
        return;
      }
      if (form.dueDate.value < form.invoiceDate.value) {
        BB.toast('The due date cannot be before the invoice date.', 'warning');
        return;
      }
      const t = calc();
      if (t.discount >= t.subtotal) {
        BB.toast('The discount must be smaller than the subtotal.', 'warning');
        return;
      }

      const payload = {
        customerId: Number(form.customerId.value),
        items: cleaned,
        discount: Number(discount || 0),
        gstPercent: Number(gstPercent || 0),
        invoiceDate: form.invoiceDate.value,
        dueDate: form.dueDate.value,
        notes: form.notes.value.trim(),
        status: existing ? undefined : (form.status.value || 'UNPAID')
      };
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        if (existing) {
          await BB.api('/invoices/' + existing.invoiceId, { method: 'PUT', body: payload });
          BB.toast('Invoice updated.', 'success');
          modal.close();
          load();
          openDetail(existing.invoiceId);
        } else {
          const created = await BB.api('/invoices', { method: 'POST', body: payload });
          BB.toast(payload.status === 'DRAFT' ? 'Draft saved.' : 'Invoice created.', 'success');
          modal.close();
          load();
          openDetail(created.invoiceId);
        }
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };

    setTimeout(() => {
      const first = rowsWrap.querySelector('[data-field="itemName"]');
      if (first) first.focus();
    }, 80);
  }

  /* ------------------------------------------------------------------ */
  /* Preview                                                             */
  /* ------------------------------------------------------------------ */

  function paper(inv, items) {
    const c = company();
    const note = inv.notes || BB.user.invoiceNotes || 'Thank you for your business.';
    const statusColor = STATUS_COLORS[inv.status] || '#64748B';
    return '<div class="paper">' +
      '<div class="paper-head">' +
        '<div>' +
          '<div class="paper-brand">' +
            '<span class="paper-mark"><svg viewBox="0 0 24 24" fill="none">' +
              '<path d="M6.5 3.5h9.2L19 6.8v13.7l-2.6-1.5-2.5 1.5-2.5-1.5-2.5 1.5-2.4-1.4V3.5Z" stroke="#fff" stroke-width="1.6" stroke-linejoin="round"/>' +
              '<path d="M9 8.6h5.4M9 12h5.4M9 15.4h3.2" stroke="#fff" stroke-width="1.6" stroke-linecap="round"/></svg></span>' +
            '<div><div class="paper-brand-name">' + BB.escape(c.name) + '</div>' +
              '<div class="paper-brand-sub">Your finances, simplified.</div></div>' +
          '</div>' +
          '<div style="margin-top:14px;font-size:11px;color:#64748B;line-height:1.6">' +
            (c.address ? BB.escape(c.address) + '<br>' : '') +
            (c.phone ? BB.escape(c.phone) + ' · ' : '') + BB.escape(c.email) +
            (c.gst ? '<br>GSTIN: ' + BB.escape(c.gst) : '') +
          '</div>' +
        '</div>' +
        '<div class="paper-title">' +
          '<h2>INVOICE</h2>' +
          '<div class="num">' + BB.escape(inv.invoiceNumber) + '</div>' +
          '<div style="margin-top:8px;display:inline-block;padding:2px 9px;border-radius:999px;font-size:10.5px;font-weight:700;' +
            'color:' + statusColor + ';background:' + BB.hexToRgba(statusColor, .12) + '">' +
            BB.statusLabel(inv.status).toUpperCase() + '</div>' +
        '</div>' +
      '</div>' +

      '<div class="paper-meta">' +
        '<div><div class="label">Billed to</div><div class="value">' + BB.escape(inv.customer || '—') + '</div>' +
          '<div style="font-size:11px;color:#64748B">' + BB.escape(inv.customerEmail || '') + '</div></div>' +
        '<div><div class="label">Invoice date</div><div class="value">' + BB.date(inv.invoiceDate) + '</div></div>' +
        '<div><div class="label">Due date</div><div class="value">' + BB.date(inv.dueDate) + '</div></div>' +
        '<div><div class="label">Amount due</div><div class="value">' + BB.money(inv.outstanding) + '</div></div>' +
      '</div>' +

      '<table>' +
        '<thead><tr><th>Description</th><th class="num">Qty</th><th class="num">Unit price</th><th class="num">Amount</th></tr></thead>' +
        '<tbody>' + items.map((it) =>
          '<tr><td>' + BB.escape(it.itemName) + '</td>' +
          '<td class="num">' + it.quantity + '</td>' +
          '<td class="num">' + BB.money(it.unitPrice) + '</td>' +
          '<td class="num">' + BB.money(Number(it.quantity) * Number(it.unitPrice)) + '</td></tr>').join('') +
        '</tbody>' +
      '</table>' +

      '<div class="paper-totals">' +
        '<div class="row"><span>Subtotal</span><span>' + BB.money(inv.subtotal) + '</span></div>' +
        (Number(inv.discount) > 0
          ? '<div class="row"><span>Discount</span><span>− ' + BB.money(inv.discount) + '</span></div>' : '') +
        (Number(inv.gstPercent) > 0
          ? '<div class="row"><span>GST (' + Number(inv.gstPercent).toFixed(2) + '%)</span><span>' +
              BB.money(inv.gstAmount) + '</span></div>' : '') +
        '<div class="row total"><span>Total</span><span>' + BB.money(inv.total) + '</span></div>' +
        (Number(inv.amountPaid) > 0
          ? '<div class="row"><span>Paid</span><span>− ' + BB.money(inv.amountPaid) + '</span></div>' +
            '<div class="row" style="font-weight:700;color:#0B1220"><span>Balance due</span><span>' +
              BB.money(inv.outstanding) + '</span></div>' : '') +
      '</div>' +

      '<div class="paper-note"><strong style="color:#334155">Notes:</strong> ' + BB.escape(note) + '</div>' +
      '<div class="paper-foot"><span>Generated by BillBuddy</span><span>' +
        BB.date(inv.invoiceDate) + '</span></div>' +
    '</div>';
  }

  /* ------------------------------------------------------------------ */
  /* Detail                                                              */
  /* ------------------------------------------------------------------ */

  async function openDetail(id) {
    state.detailId = id;
    const modal = BB.modal({
      title: 'Invoice preview',
      subtitle: 'Loading…',
      size: 'xwide',
      body: '<div class="skeleton" style="height:420px"></div>'
    });
    try {
      const inv = await BB.api('/invoices/' + id);
      modal.root.querySelector('.modal-title').textContent = inv.invoiceNumber;
      modal.root.querySelector('.modal-sub').textContent =
        inv.customer + ' · ' + BB.statusLabel(inv.status);
      modal.body.innerHTML =
        paper(inv, inv.items || []) +
        '<div class="card tight mt-16">' +
          '<div class="card-head" style="margin-bottom:8px">' +
            '<div><div class="card-title">Payments received</div>' +
            '<div class="card-sub">' + (inv.payments || []).length + ' record' +
              ((inv.payments || []).length === 1 ? '' : 's') + ' · ' + BB.money(inv.amountPaid) + ' of ' +
              BB.money(inv.total) + '</div></div>' +
            (Number(inv.outstanding) > 0 && !['DRAFT', 'CANCELLED'].includes(inv.status)
              ? '<button class="btn btn-sm btn-primary" data-pay><i data-lucide="credit-card"></i> Record payment</button>'
              : '') +
          '</div>' +
          ((inv.payments || []).length
            ? '<div class="list">' + inv.payments.map((p) =>
                '<div class="list-row" style="padding:8px 0">' +
                  '<span class="kpi-icon" style="width:30px;height:30px;border-radius:9px">' +
                    '<i data-lucide="banknote" style="color:var(--income)"></i></span>' +
                  '<div class="grow"><div class="list-title">' + methodLabel(p.method) +
                    (p.reference ? ' · ' + BB.escape(p.reference) : '') + '</div>' +
                    '<div class="list-sub">' + BB.escape(p.prettyDate || BB.date(p.date)) +
                    (p.notes ? ' · ' + BB.escape(p.notes) : '') + '</div></div>' +
                  '<span class="list-amount amount-pos">' + BB.money(p.amount) + '</span>' +
                '</div>').join('') + '</div>'
            : '<div class="tiny muted" style="padding:8px 0">No payments recorded yet.</div>') +
        '</div>';

      const canEdit = !['PAID', 'CANCELLED'].includes(inv.status) && Number(inv.amountPaid) === 0;
      const canCancel = !['PAID', 'CANCELLED', 'DRAFT'].includes(inv.status) && Number(inv.amountPaid) === 0;
      const canDelete = ['DRAFT', 'CANCELLED'].includes(inv.status) && Number(inv.amountPaid) === 0;
      const canPay = Number(inv.outstanding) > 0 && !['DRAFT', 'CANCELLED'].includes(inv.status);

      const footer = document.createElement('div');
      footer.className = 'flex gap-10 wrap';
      footer.style.justifyContent = 'flex-end';
      footer.innerHTML =
        (canDelete ? '<button class="btn btn-danger" data-delete><i data-lucide="trash-2"></i> Delete</button>' : '') +
        (inv.storedStatus === 'DRAFT' ? '<button class="btn" data-finalise><i data-lucide="send"></i> Finalise</button>' : '') +
        (canCancel ? '<button class="btn" data-cancel-invoice><i data-lucide="x-circle"></i> Cancel invoice</button>' : '') +
        '<button class="btn" data-print><i data-lucide="printer"></i> Print</button>' +
        '<button class="btn" data-pdf><i data-lucide="download"></i> PDF</button>' +
        (canEdit ? '<button class="btn" data-edit><i data-lucide="pencil"></i> Edit</button>' : '') +
        (canPay ? '<button class="btn btn-primary" data-pay><i data-lucide="credit-card"></i> Record payment</button>' : '');
      modal.root.querySelector('.modal-foot').appendChild(footer);
      BB.icons(modal.root);

      footer.querySelector('[data-print]').addEventListener('click', () => printInvoice(inv, inv.items || []));
      footer.querySelector('[data-pdf]').addEventListener('click', () => invoicePdf(inv, inv.items || []));
      modal.root.querySelectorAll('[data-pay]').forEach((b) =>
        b.addEventListener('click', () => openPayment(inv, modal)));
      const edit = footer.querySelector('[data-edit]');
      if (edit) edit.addEventListener('click', () => { modal.close(); openForm(inv); });
      const del = footer.querySelector('[data-delete]');
      if (del) del.addEventListener('click', () => removeInvoice(inv, modal));
      const fin = footer.querySelector('[data-finalise]');
      if (fin) fin.addEventListener('click', () => finalise(inv, modal));
      const cancel = footer.querySelector('[data-cancel-invoice]');
      if (cancel) cancel.addEventListener('click', () => cancelInvoice(inv, modal));
    } catch (err) {
      modal.body.innerHTML = '<div class="empty-state"><div class="empty-title">Could not load invoice</div>' +
        '<div class="empty-sub">' + BB.escape(err.message) + '</div></div>';
    }
  }

  async function openPaymentById(id) {
    try {
      const inv = await BB.api('/invoices/' + id);
      openPayment(inv, null);
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function openPayment(inv, detailModal) {
    if (Number(inv.outstanding) <= 0) {
      BB.toast('This invoice is already fully paid.', 'info');
      return;
    }
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="card tight mb-16" style="background:var(--card-2)">' +
        '<div class="flex-between"><div><div class="card-title">' + BB.escape(inv.invoiceNumber) + '</div>' +
          '<div class="card-sub">' + BB.escape(inv.customer || '') + '</div></div>' +
          '<div style="text-align:right"><div class="tiny muted">Balance due</div>' +
            '<div class="mono" style="font-size:18px;font-weight:700">' + BB.money(inv.outstanding) + '</div></div>' +
        '</div>' +
      '</div>' +
      '<form id="payment-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Amount (₹)</label>' +
          '<input class="input" name="amount" type="number" min="0.01" step="0.01" max="' +
            Number(inv.outstanding).toFixed(2) + '" value="' + Number(inv.outstanding).toFixed(2) + '" required>' +
          '<span class="tiny muted">Partial payments are allowed. Maximum ' + BB.money(inv.outstanding) + '.</span></div>' +
        '<div class="field"><label>Method</label><select class="select" name="paymentMethod">' +
          METHODS.map(([v, l]) => '<option value="' + v + '">' + l + '</option>').join('') + '</select></div>' +
        '<div class="field"><label>Payment date</label>' +
          '<input class="input" name="paymentDate" type="date" value="' + BB.today() + '" required></div>' +
        '<div class="field"><label>Reference (optional)</label>' +
          '<input class="input" name="reference" placeholder="UTR, cheque no. or txn id"></div>' +
        '<div class="field"><label>Notes (optional)</label>' +
          '<input class="input" name="notes" placeholder="Remark"></div>' +
      '</form>';

    const modal = BB.modal({ title: 'Record payment', subtitle: 'Updates the invoice status automatically.', body });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save><i data-lucide="check"></i> Record payment</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const form = body.querySelector('form');
      const amount = Number(form.amount.value);
      if (!amount || amount <= 0) {
        BB.toast('Enter an amount greater than zero.', 'warning');
        return;
      }
      if (amount > Number(inv.outstanding) + 0.001) {
        BB.toast('Amount cannot exceed the balance of ' + BB.money(inv.outstanding) + '.', 'error');
        return;
      }
      if (!form.paymentDate.value) {
        BB.toast('Choose the payment date.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        await BB.api('/payments', {
          method: 'POST',
          body: {
            invoiceId: inv.invoiceId,
            amount: amount,
            paymentMethod: form.paymentMethod.value,
            paymentDate: form.paymentDate.value,
            referenceNumber: form.reference.value.trim(),
            notes: form.notes.value.trim()
          }
        });
        BB.toast('Payment recorded.', 'success');
        modal.close();
        load();
        if (detailModal) { detailModal.close(); }
        openDetail(inv.invoiceId);
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };
    BB.icons(body);
  }

  /* ------------------------------------------------------------------ */
  /* Status changes / delete                                             */
  /* ------------------------------------------------------------------ */

  async function finalise(inv, modal) {
    try {
      await BB.api('/invoices/' + inv.invoiceId + '/finalise', { method: 'POST' });
      BB.toast('Invoice finalised — it can now receive payments.', 'success');
      modal.close();
      load();
      openDetail(inv.invoiceId);
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  async function cancelInvoice(inv, modal) {
    const ok = await BB.confirm({
      title: 'Cancel this invoice?',
      message: 'Cancelling ' + inv.invoiceNumber + ' removes it from outstanding totals. This cannot be undone.',
      confirmLabel: 'Cancel invoice'
    });
    if (!ok) return;
    try {
      await BB.api('/invoices/' + inv.invoiceId + '/cancel', { method: 'POST' });
      BB.toast('Invoice cancelled.', 'success');
      modal.close();
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  async function removeInvoice(inv, modal) {
    const ok = await BB.confirm({
      title: 'Delete invoice?',
      message: 'Permanently delete ' + inv.invoiceNumber + '? Only drafts and cancelled invoices can be removed.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/invoices/' + inv.invoiceId, { method: 'DELETE' });
      BB.toast('Invoice deleted.', 'success');
      modal.close();
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* PDF / print                                                         */
  /* ------------------------------------------------------------------ */

  async function downloadPdfById(id) {
    try {
      const inv = await BB.api('/invoices/' + id);
      invoicePdf(inv, inv.items || []);
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function invoicePdf(inv, items) {
    const c = company();
    BB.pdf({
      filename: inv.invoiceNumber + '.pdf',
      draw: (ctx) => {
        BB.doc.header(ctx, 'INVOICE', inv.invoiceNumber, [
          { label: 'Issued', value: BB.date(inv.invoiceDate) },
          { label: 'Due', value: BB.date(inv.dueDate) },
          { label: 'Status', value: BB.statusLabel(inv.status) },
          { label: 'Amount due', value: BB.money(inv.outstanding) }
        ]);

        ctx.font = '700 10px Inter, Segoe UI, sans-serif';
        ctx.fillStyle = '#64748B';
        ctx.fillText('FROM', 56, 178);
        ctx.fillText('BILL TO', 330, 178);

        ctx.fillStyle = '#0B1220';
        ctx.font = '700 13px Inter, Segoe UI, sans-serif';
        ctx.fillText(BB.trimTo(ctx, c.name, 250), 56, 198);
        ctx.fillText(BB.trimTo(ctx, inv.customer || '—', 500), 330, 198);
        ctx.font = '400 11px Inter, Segoe UI, sans-serif';
        ctx.fillStyle = '#475569';
        wrapText(ctx, c.address, 56, 216, 250, 15);
        ctx.fillText(BB.trimTo(ctx, c.email, 250), 56, 232);
        if (c.phone) ctx.fillText(BB.trimTo(ctx, c.phone, 250), 56, 247);
        if (c.gst) ctx.fillText('GSTIN: ' + c.gst, 56, 262);
        ctx.fillText(BB.trimTo(ctx, inv.customerEmail || '', 500), 330, 216);

        BB.doc.sectionTitle(ctx, 'Line items', 296);
        const widths = [418, 70, 150, 150];
        BB.doc.row(ctx, 322, ['Description', 'Qty', 'Unit price', 'Amount'],
          { bold: true, size: 10, color: '#64748B', widths });
        let y = 348;
        items.forEach((it) => {
          if (y > 820) return;
          BB.doc.row(ctx, y, [it.itemName, String(it.quantity), BB.money(it.unitPrice),
            BB.money(Number(it.quantity) * Number(it.unitPrice))], { widths, size: 11 });
          y += 24;
        });

        y = Math.max(y + 14, 870);
        BB.doc.totalsRow(ctx, y, 'Subtotal', BB.money(inv.subtotal), false); y += 22;
        if (Number(inv.discount) > 0) {
          BB.doc.totalsRow(ctx, y, 'Discount', '− ' + BB.money(inv.discount), false); y += 22;
        }
        if (Number(inv.gstPercent) > 0) {
          BB.doc.totalsRow(ctx, y, 'GST (' + Number(inv.gstPercent).toFixed(2) + '%)',
            BB.money(inv.gstAmount), false); y += 22;
        }
        BB.doc.totalsRow(ctx, y, 'Total', BB.money(inv.total), true); y += 28;
        if (Number(inv.amountPaid) > 0) {
          BB.doc.totalsRow(ctx, y, 'Paid', '− ' + BB.money(inv.amountPaid), false); y += 22;
          BB.doc.totalsRow(ctx, y, 'Balance due', BB.money(inv.outstanding), true);
        }

        ctx.fillStyle = '#64748B';
        ctx.font = '700 10px Inter, Segoe UI, sans-serif';
        ctx.fillText('NOTES', 56, 1000);
        ctx.fillStyle = '#334155';
        ctx.font = '400 11px Inter, Segoe UI, sans-serif';
        wrapText(ctx, inv.notes || BB.user.invoiceNotes || 'Thank you for your business.', 56, 1018, 500, 15);

        BB.doc.footer(ctx, c.name + (c.email ? ' · ' + c.email : ''));
      }
    });
  }

  function wrapText(ctx, text, x, y, maxWidth, lineHeight) {
    if (!text) return y;
    const words = String(text).split(/\s+/);
    let line = '';
    words.forEach((word) => {
      const test = line ? line + ' ' + word : word;
      if (ctx.measureText(test).width > maxWidth && line) {
        ctx.fillText(line, x, y);
        line = word;
        y += lineHeight;
      } else {
        line = test;
      }
    });
    if (line) ctx.fillText(line, x, y);
    return y + lineHeight;
  }

  function printInvoice(inv, items) {
    const c = company();
    const css =
      '@page{size:A4;margin:14mm}' +
      'body{font-family:Inter,Segoe UI,sans-serif;color:#0B1220;margin:0}' +
      '.paper{background:#fff;color:#0B1220;font-size:12px;line-height:1.5}' +
      '.paper-head{display:flex;justify-content:space-between;gap:24px;align-items:flex-start}' +
      '.paper-brand{display:flex;align-items:center;gap:10px}' +
      '.paper-mark{width:38px;height:38px;border-radius:11px;background:#7C5CFC;display:grid;place-items:center}' +
      '.paper-mark svg{width:21px;height:21px}' +
      '.paper-brand-name{font-size:17px;font-weight:750}' +
      '.paper-brand-sub{font-size:10.5px;color:#64748B}' +
      '.paper-title{text-align:right}.paper-title h2{margin:0;font-size:24px;letter-spacing:-.03em}' +
      '.paper-title .num{font-size:12px;color:#7C5CFC;font-weight:700}' +
      '.paper-meta{display:flex;gap:34px;margin-top:24px;padding-top:18px;border-top:1px solid #E2E8F0;flex-wrap:wrap}' +
      '.paper-meta .label{font-size:9.5px;letter-spacing:.08em;text-transform:uppercase;color:#94A3B8;font-weight:700}' +
      '.paper-meta .value{font-size:12px;font-weight:600;margin-top:2px}' +
      '.paper table{width:100%;border-collapse:collapse;margin-top:22px}' +
      '.paper th{text-align:left;font-size:9.5px;letter-spacing:.07em;text-transform:uppercase;color:#94A3B8;' +
        'font-weight:700;padding:8px;border-bottom:1.5px solid #0B1220}' +
      '.paper td{padding:9px 8px;border-bottom:1px solid #EEF2F7;font-size:11.5px;color:#334155}' +
      '.paper .num{text-align:right;white-space:nowrap}' +
      '.paper-totals{margin-left:auto;width:280px;margin-top:16px}' +
      '.paper-totals .row{display:flex;justify-content:space-between;padding:5px 0;font-size:12px;color:#475569}' +
      '.paper-totals .row.total{border-top:1.5px solid #0B1220;margin-top:6px;padding-top:9px;' +
        'font-size:16px;font-weight:750;color:#0B1220}' +
      '.paper-note{margin-top:22px;padding-top:14px;border-top:1px solid #E2E8F0;color:#64748B;font-size:11px}' +
      '.paper-foot{margin-top:12px;display:flex;justify-content:space-between;color:#94A3B8;font-size:10px}';

    const win = window.open('', '_blank', 'width=920,height=1200');
    if (!win) {
      BB.toast('Your browser blocked the print window. Allow pop-ups for localhost.', 'warning');
      return;
    }
    win.document.open();
    win.document.write('<!DOCTYPE html><html><head><meta charset="UTF-8"><title>' +
      BB.escape(inv.invoiceNumber) + '</title><style>' + css + '</style></head><body>' +
      paper(inv, items) +
      '<script>window.onload=function(){setTimeout(function(){window.print();},250);};<\/script>' +
      '</body></html>');
    win.document.close();
    win.focus();
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.querySelectorAll('[data-status]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('[data-status]').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      state.status = btn.dataset.status;
      load();
    });
  });

  document.getElementById('new-btn').addEventListener('click', () => openForm(null));
  document.getElementById('clear-filters').addEventListener('click', () => {
    state.status = '';
    els.search.value = '';
    els.customer.value = '';
    els.from.value = '';
    els.to.value = '';
    document.querySelectorAll('[data-status]').forEach((b) => b.classList.toggle('active', b.dataset.status === ''));
    load();
  });

  ['customer', 'from', 'to'].forEach((key) => els[key].addEventListener('change', load));
  let timer = null;
  els.search.addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(load, 280);
  });

  await loadCustomers();
  await load();

  if (BB.qs('new')) openForm(null);
  if (BB.qs('invoice')) openDetail(Number(BB.qs('invoice')));
})();
