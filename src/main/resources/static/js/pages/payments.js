/* Payments page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'payments',
    title: 'Payments',
    subtitle: 'Receipts and reconciliation'
  });
  if (!shell) return;

  const METHODS = [['CASH', 'Cash'], ['UPI', 'UPI'], ['CARD', 'Card'], ['DEBIT_CARD', 'Debit card'],
    ['CREDIT_CARD', 'Credit card'], ['BANK_TRANSFER', 'Bank transfer']];
  const methodLabel = (value) => (METHODS.find((m) => m[0] === value) || ['', value || '—'])[1];

  const state = { payments: [], openInvoices: [] };

  const els = {
    rows: document.getElementById('rows'),
    stats: document.getElementById('stats'),
    search: document.getElementById('search'),
    method: document.getElementById('method'),
    from: document.getElementById('from'),
    to: document.getElementById('to'),
    countLabel: document.getElementById('count-label')
  };

  function query() {
    const q = new URLSearchParams();
    if (els.method.value) q.set('method', els.method.value);
    if (els.from.value) q.set('from', els.from.value);
    if (els.to.value) q.set('to', els.to.value);
    if (els.search.value.trim()) q.set('search', els.search.value.trim());
    return q.toString();
  }

  async function load() {
    try {
      const data = await BB.api('/payments?' + query());
      state.payments = data.payments || [];
      renderStats(data);
      renderRows();
      els.countLabel.textContent = state.payments.length + ' payment' +
        (state.payments.length === 1 ? '' : 's');
      BB.icons();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function renderStats(data) {
    const methods = data.byMethod || {};
    let topMethod = '—';
    let topValue = -1;
    Object.keys(methods).forEach((key) => {
      const value = Number(methods[key] || 0);
      if (value > topValue) { topValue = value; topMethod = methodLabel(key); }
    });
    const avg = data.total ? Number(data.totalAmount || 0) / data.total : 0;
    els.stats.innerHTML =
      '<div><div class="label">Received</div><div class="value amount-pos">' + BB.money(data.totalAmount) + '</div></div>' +
      '<div><div class="label">Payments</div><div class="value">' + (data.total || 0) + '</div></div>' +
      '<div><div class="label">Average</div><div class="value">' + BB.money(avg) + '</div></div>' +
      '<div><div class="label">Top method</div><div class="value" style="font-size:13px">' +
        (topMethod === '—' ? '—' : topMethod + ' · ' + BB.money(topValue)) + '</div></div>';
  }

  function renderRows() {
    if (!state.payments.length) {
      els.rows.innerHTML = BB.emptyRow(8, 'No payments found',
        'Record a payment against an invoice, or clear the filters.');
      return;
    }
    els.rows.innerHTML = state.payments.map((p) =>
      '<tr data-id="' + p.paymentId + '">' +
        '<td class="mono" style="font-size:12px">RCPT-' + String(p.paymentId).padStart(5, '0') + '</td>' +
        '<td><a class="mono" style="font-size:12px;color:var(--primary-2)" href="/invoices.html?invoice=' +
          p.invoiceId + '">' + BB.escape(p.invoiceNumber || '—') + '</a></td>' +
        '<td>' + BB.escape(p.customer || '—') + '</td>' +
        '<td><span class="badge badge-partial">' + methodLabel(p.method) + '</span></td>' +
        '<td class="muted">' + BB.escape(p.reference || '—') + '</td>' +
        '<td class="muted">' + BB.date(p.date) + '</td>' +
        '<td class="num amount-pos">' + p.formatted + '</td>' +
        '<td><div class="row-actions">' +
          '<button class="btn btn-sm btn-ghost" data-receipt title="Receipt PDF"><i data-lucide="receipt"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-view title="Payment details"><i data-lucide="eye"></i></button>' +
        '</div></td>' +
      '</tr>').join('');

    els.rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const payment = state.payments.find((p) => p.paymentId === Number(row.dataset.id));
      row.querySelector('[data-receipt]').addEventListener('click', () => receiptPdf(payment));
      row.querySelector('[data-view]').addEventListener('click', () => openDetail(payment));
    });
  }

  /* ------------------------------------------------------------------ */
  /* Record a payment                                                    */
  /* ------------------------------------------------------------------ */

  async function loadOpenInvoices() {
    const data = await BB.api('/invoices');
    state.openInvoices = (data.invoices || []).filter((inv) =>
      Number(inv.outstanding) > 0 && !['DRAFT', 'CANCELLED'].includes(inv.status));
  }

  async function openPaymentModal() {
    try {
      await loadOpenInvoices();
    } catch (err) {
      BB.toast(err.message, 'error');
      return;
    }
    if (!state.openInvoices.length) {
      BB.toast('There are no unpaid invoices to settle.', 'info');
      return;
    }

    const options = state.openInvoices.map((inv) =>
      '<option value="' + inv.invoiceId + '" data-outstanding="' + inv.outstanding + '" data-total="' + inv.total + '">' +
      BB.escape(inv.invoiceNumber) + ' · ' + BB.escape(inv.customer || '') + ' · ' + inv.outstandingFormatted + ' due</option>').join('');

    const body = document.createElement('div');
    body.innerHTML =
      '<form id="payment-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Invoice</label><select class="select" name="invoiceId">' +
          options + '</select></div>' +
        '<div class="field span-2"><label>Amount (₹)</label>' +
          '<input class="input" name="amount" type="number" min="0.01" step="0.01" required>' +
          '<span class="tiny muted" data-helper></span></div>' +
        '<div class="field"><label>Method</label><select class="select" name="paymentMethod">' +
          METHODS.map(([v, l]) => '<option value="' + v + '">' + l + '</option>').join('') + '</select></div>' +
        '<div class="field"><label>Payment date</label>' +
          '<input class="input" name="paymentDate" type="date" value="' + BB.today() + '" required></div>' +
        '<div class="field"><label>Reference</label>' +
          '<input class="input" name="reference" placeholder="UTR / cheque / txn id"></div>' +
        '<div class="field"><label>Notes</label>' +
          '<input class="input" name="notes" placeholder="Optional remark"></div>' +
      '</form>';

    const modal = BB.modal({ title: 'Record payment', subtitle: 'Partial and full settlements are supported.', body });
    const form = body.querySelector('form');
    const helper = body.querySelector('[data-helper]');

    function syncInvoice() {
      const option = form.invoiceId.options[form.invoiceId.selectedIndex];
      const outstanding = Number(option.dataset.outstanding || 0);
      form.amount.max = outstanding.toFixed(2);
      form.amount.value = outstanding.toFixed(2);
      helper.textContent = 'Balance due ' + BB.money(outstanding) + '. Enter a smaller amount for a partial payment.';
    }
    form.invoiceId.addEventListener('change', syncInvoice);
    syncInvoice();

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save><i data-lucide="check"></i> Record payment</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const option = form.invoiceId.options[form.invoiceId.selectedIndex];
      const outstanding = Number(option.dataset.outstanding || 0);
      const amount = Number(form.amount.value);
      if (!amount || amount <= 0) {
        BB.toast('Enter an amount greater than zero.', 'warning');
        return;
      }
      if (amount > outstanding + 0.001) {
        BB.toast('Amount cannot exceed the balance of ' + BB.money(outstanding) + '.', 'error');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        await BB.api('/payments', {
          method: 'POST',
          body: {
            invoiceId: Number(form.invoiceId.value),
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
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };

    BB.icons(body);
    setTimeout(() => form.amount.focus(), 60);
  }

  /* ------------------------------------------------------------------ */
  /* Detail / receipt                                                    */
  /* ------------------------------------------------------------------ */

  function openDetail(p) {
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="flex-between mb-16" style="align-items:flex-start">' +
        '<div><div style="font-size:26px;font-weight:700;letter-spacing:-.035em" class="amount-pos">' +
          p.formatted + '</div><div class="muted tiny">' + BB.date(p.date) + '</div></div>' +
        '<span class="badge badge-partial">' + methodLabel(p.method) + '</span>' +
      '</div>' +
      '<div class="form-grid">' +
        '<div class="field"><label>Receipt</label><div class="input mono">RCPT-' +
          String(p.paymentId).padStart(5, '0') + '</div></div>' +
        '<div class="field"><label>Invoice</label><div class="input mono">' + BB.escape(p.invoiceNumber || '—') + '</div></div>' +
        '<div class="field"><label>Customer</label><div class="input">' + BB.escape(p.customer || '—') + '</div></div>' +
        '<div class="field"><label>Reference</label><div class="input">' + BB.escape(p.reference || '—') + '</div></div>' +
        '<div class="field span-2"><label>Notes</label><div class="input" style="min-height:54px">' +
          BB.escape(p.notes || 'No notes') + '</div></div>' +
      '</div>';

    const modal = BB.modal({ title: 'Payment details', body });
    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML = '<button class="btn" data-close>Close</button>' +
      '<a class="btn" href="/invoices.html?invoice=' + p.invoiceId + '"><i data-lucide="file-text"></i> Open invoice</a>' +
      '<button class="btn btn-primary" data-receipt><i data-lucide="download"></i> Receipt PDF</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-close]').onclick = modal.close;
    footer.querySelector('[data-receipt]').onclick = () => receiptPdf(p);
    BB.icons(modal.root);
  }

  async function receiptPdf(p) {
    try {
      const data = await BB.api('/payments/' + p.paymentId + '/receipt');
      const u = BB.user || {};
      BB.pdf({
        filename: data.receiptNumber + '.pdf',
        draw: (ctx) => {
          BB.doc.header(ctx, 'RECEIPT', data.receiptNumber, [
            { label: 'Date', value: BB.date(data.date) },
            { label: 'Method', value: methodLabel(data.method) },
            { label: 'Invoice', value: data.invoiceNumber || '—' },
            { label: 'Customer', value: data.customer || '—' }
          ]);

          BB.doc.sectionTitle(ctx, 'Payment received', 190);
          BB.doc.row(ctx, 220, ['Field', 'Detail'], { bold: true, size: 10, color: '#64748B', widths: [300, 488] });
          let y = 248;
          const rows = [
            ['Receipt number', data.receiptNumber],
            ['Received from', data.customer || '—'],
            ['Against invoice', data.invoiceNumber || '—'],
            ['Payment method', methodLabel(data.method)],
            ['Reference', data.reference || '—'],
            ['Payment date', BB.date(data.date)],
            ['Recorded by', (u.businessName || u.name || 'BillBuddy')],
            ['Notes', data.notes || '—']
          ];
          rows.forEach((row) => {
            BB.doc.row(ctx, y, row, { widths: [300, 488], size: 11 });
            y += 25;
          });

          ctx.fillStyle = '#0B1220';
          ctx.font = '700 12px Inter, Segoe UI, sans-serif';
          ctx.fillText('Amount received', 56, y + 36);
          ctx.font = '700 30px Inter, Segoe UI, sans-serif';
          ctx.fillText(BB.money(data.amount), 56, y + 70);
          ctx.font = '400 11px Inter, Segoe UI, sans-serif';
          ctx.fillStyle = '#64748B';
          ctx.fillText('This is a computer-generated receipt.', 56, y + 94);

          BB.doc.footer(ctx, 'BillBuddy payment receipt');
        }
      });
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* CSV export (built client-side from the filtered list)               */
  /* ------------------------------------------------------------------ */

  function exportCsv() {
    if (!state.payments.length) {
      BB.toast('There is nothing to export with the current filters.', 'info');
      return;
    }
    const esc = (value) => '"' + String(value == null ? '' : value).replace(/"/g, '""') + '"';
    const lines = ['Receipt,Invoice,Customer,Method,Reference,Date,Amount,Notes'];
    state.payments.forEach((p) => {
      lines.push([
        'RCPT-' + String(p.paymentId).padStart(5, '0'),
        p.invoiceNumber, p.customer, p.method, p.reference, p.date, p.amount, p.notes
      ].map(esc).join(','));
    });
    const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'billbuddy-payments.csv';
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1200);
    BB.toast('Download started: billbuddy-payments.csv', 'success');
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.getElementById('new-btn').addEventListener('click', openPaymentModal);
  document.getElementById('export-btn').addEventListener('click', exportCsv);
  document.getElementById('clear-filters').addEventListener('click', () => {
    els.search.value = '';
    els.method.value = '';
    els.from.value = '';
    els.to.value = '';
    load();
  });

  ['method', 'from', 'to'].forEach((key) => els[key].addEventListener('change', load));
  let timer = null;
  els.search.addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(load, 280);
  });

  await load();
  if (BB.qs('new')) openPaymentModal();
})();
