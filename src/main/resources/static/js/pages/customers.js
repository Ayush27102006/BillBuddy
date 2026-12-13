/* Customers page controller */
(async function () {
  const shell = await BB.shell({
    active: 'customers',
    title: 'Customers',
    subtitle: 'Your client list and balances'
  });
  if (!shell) return;

  let customers = [];

  /* ------------------------------------------------------------------ */
  /* List                                                                */
  /* ------------------------------------------------------------------ */

  async function load() {
    const search = document.getElementById('search').value.trim();
    const sort = document.getElementById('sort').value;
    try {
      const data = await BB.api('/customers?search=' + encodeURIComponent(search) + '&sort=' + sort + '&dir=' +
        (sort === 'name' ? 'asc' : 'desc'));
      customers = data.customers;
      render();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function render() {
    const rows = document.getElementById('rows');
    if (!customers.length) {
      rows.innerHTML = BB.emptyRow(6, 'No customers yet',
        'Add a customer to start raising invoices and tracking payments.');
    } else {
      rows.innerHTML = customers.map((c) =>
        '<tr data-id="' + c.customerId + '">' +
          '<td><div class="flex gap-10" style="min-width:0">' +
            '<span class="avatar" style="background:' + BB.avatarColor(c.name) + '">' + BB.escape(c.initials) + '</span>' +
            '<div style="min-width:0"><div class="list-title">' + BB.escape(c.name) + '</div>' +
            '<div class="list-sub">' + BB.escape(c.email) + '</div></div></div></td>' +
          '<td class="muted mono">' + BB.escape(c.phone || '—') + '</td>' +
          '<td class="num">' + (c.invoiceCount || 0) + '</td>' +
          '<td class="num ' + (Number(c.outstanding) > 0 ? 'amount-neg' : 'muted') + '">' + c.outstandingFormatted + '</td>' +
          '<td class="muted">' + BB.date(c.createdAt) + '</td>' +
          '<td><div class="row-actions">' +
            '<button class="btn btn-sm btn-ghost" data-view title="View profile"><i data-lucide="eye"></i></button>' +
            '<button class="btn btn-sm btn-ghost" data-edit title="Edit"><i data-lucide="pencil"></i></button>' +
            '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
          '</div></td>' +
        '</tr>').join('');
    }
    document.getElementById('count-label').textContent =
      customers.length + ' customer' + (customers.length === 1 ? '' : 's');

    const outstanding = customers.reduce((sum, c) => sum + Number(c.outstanding || 0), 0);
    const invoices = customers.reduce((sum, c) => sum + Number(c.invoiceCount || 0), 0);
    document.getElementById('stats').innerHTML =
      '<div><div class="label">Total customers</div><div class="value">' + customers.length + '</div></div>' +
      '<div><div class="label">With unpaid invoices</div><div class="value">' +
        customers.filter((c) => Number(c.outstanding) > 0).length + '</div></div>' +
      '<div><div class="label">Total outstanding</div><div class="value">' + BB.money(outstanding) + '</div></div>' +
      '<div><div class="label">Invoices raised</div><div class="value">' + invoices + '</div></div>';

    rows.querySelectorAll('tr[data-id]').forEach((row) => {
      const id = Number(row.dataset.id);
      row.querySelector('[data-view]').addEventListener('click', (e) => { e.stopPropagation(); openProfile(id); });
      row.querySelector('[data-edit]').addEventListener('click', (e) => { e.stopPropagation(); openForm(find(id)); });
      row.querySelector('[data-delete]').addEventListener('click', (e) => { e.stopPropagation(); remove(id); });
    });
    BB.icons();
  }

  function find(id) {
    return customers.find((c) => c.customerId === id);
  }

  /* ------------------------------------------------------------------ */
  /* Create / edit                                                       */
  /* ------------------------------------------------------------------ */

  function openForm(customer) {
    const editing = !!customer;
    const c = customer || { name: '', email: '', phone: '', address: '' };
    const body = document.createElement('div');
    body.innerHTML =
      '<form id="customer-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Full name</label>' +
          '<input class="input" name="name" value="' + BB.escape(c.name) + '" placeholder="Krrish Kumar" required></div>' +
        '<div class="field"><label>Email</label>' +
          '<input class="input" name="email" type="email" value="' + BB.escape(c.email) + '" placeholder="krrish@example.com" required></div>' +
        '<div class="field"><label>Mobile</label>' +
          '<input class="input" name="phone" value="' + BB.escape(c.phone || '') + '" placeholder="9876543210" maxlength="10" required></div>' +
        '<div class="field span-2"><label>Billing address</label>' +
          '<textarea class="textarea" name="address" placeholder="Street, city, state, PIN" required>' + BB.escape(c.address || '') + '</textarea></div>' +
      '</form>';

    const modal = BB.modal({
      title: editing ? 'Edit customer' : 'Add customer',
      subtitle: editing ? 'Changes apply everywhere immediately.' : 'Customers can be billed as soon as they are added.',
      body: body
    });

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML =
      '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save>' + (editing ? 'Save changes' : 'Add customer') + '</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const form = body.querySelector('form');
      const payload = {
        name: form.name.value.trim(),
        email: form.email.value.trim(),
        phone: form.phone.value.trim(),
        address: form.address.value.trim()
      };
      if (!payload.name || !payload.email || !payload.phone || !payload.address) {
        BB.toast('Please complete every field.', 'warning');
        return;
      }
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        if (editing) {
          await BB.api('/customers/' + c.customerId, { method: 'PUT', body: payload });
          BB.toast('Customer updated.', 'success');
        } else {
          await BB.api('/customers', { method: 'POST', body: payload });
          BB.toast('Customer added.', 'success');
        }
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };
  }

  async function remove(id) {
    const customer = find(id);
    const ok = await BB.confirm({
      title: 'Delete customer?',
      message: 'Delete ' + (customer ? customer.name : 'this customer') +
        '? Customers with invoices cannot be deleted — that protects your billing history.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/customers/' + id, { method: 'DELETE' });
      BB.toast('Customer deleted.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* Profile drawer                                                      */
  /* ------------------------------------------------------------------ */

  async function openProfile(id) {
    const modal = BB.modal({ title: 'Customer profile', subtitle: 'Loading…', size: 'wide', body: '<div class="skeleton" style="height:220px"></div>' });
    try {
      const data = await BB.api('/customers/' + id + '/history');
      const c = data.customer;
      modal.root.querySelector('.modal-title').textContent = c.name;
      modal.root.querySelector('.modal-sub').textContent = c.email + ' · ' + (c.phone || '');
      modal.body.innerHTML =
        '<div class="flex gap-14 mb-16" style="align-items:flex-start">' +
          '<span class="avatar" style="width:52px;height:52px;border-radius:14px;font-size:16px;background:' + BB.avatarColor(c.name) + '">' + BB.escape(c.initials) + '</span>' +
          '<div class="grow"><div style="font-size:15px;font-weight:640">' + BB.escape(c.name) + '</div>' +
            '<div class="muted tiny">' + BB.escape(c.address || 'No address on file') + '</div></div>' +
          '<button class="btn btn-sm" data-pdf><i data-lucide="download"></i> Statement</button>' +
        '</div>' +
        '<div class="stat-strip mb-16">' +
          '<div><div class="label">Invoices</div><div class="value">' + data.invoiceCount + '</div></div>' +
          '<div><div class="label">Billed</div><div class="value">' + BB.money(data.billed) + '</div></div>' +
          '<div><div class="label">Received</div><div class="value amount-pos">' + BB.money(data.received) + '</div></div>' +
          '<div><div class="label">Outstanding</div><div class="value amount-neg">' + BB.money(data.outstanding) + '</div></div>' +
        '</div>' +
        '<div class="tabs"><button class="tab active" data-tab="invoices">Invoices</button>' +
          '<button class="tab" data-tab="payments">Payments</button></div>' +
        '<div id="profile-tab-body"></div>';

      const invoicesHtml = '<div class="table-wrap"><table class="data"><thead><tr><th>Invoice</th><th>Date</th><th>Due</th><th>Status</th><th class="num">Total</th><th class="num">Paid</th></tr></thead><tbody>' +
        (data.invoices.length ? data.invoices.map((inv) =>
          '<tr><td class="mono">' + BB.escape(inv.invoiceNumber) + '</td><td class="muted">' + BB.date(inv.invoiceDate) + '</td>' +
          '<td class="muted">' + BB.date(inv.dueDate) + '</td>' +
          '<td><span class="badge ' + BB.statusClass(inv.status) + '">' + BB.statusLabel(inv.status) + '</span></td>' +
          '<td class="num">' + BB.money(inv.total) + '</td><td class="num muted">' + BB.money(inv.amountPaid) + '</td></tr>').join('')
          : '<tr><td colspan="6"><div class="table-empty">No invoices for this customer yet.</div></td></tr>') +
        '</tbody></table></div>';

      const paymentsHtml = '<div class="table-wrap"><table class="data"><thead><tr><th>Invoice</th><th>Method</th><th>Date</th><th class="num">Amount</th></tr></thead><tbody>' +
        (data.payments.length ? data.payments.map((p) =>
          '<tr><td class="mono">' + BB.escape(p.invoiceNumber) + '</td><td>' + BB.escape(p.method || '—') + '</td>' +
          '<td class="muted">' + BB.date(p.date) + '</td><td class="num amount-pos">' + p.formatted + '</td></tr>').join('')
          : '<tr><td colspan="4"><div class="table-empty">No payments received yet.</div></td></tr>') +
        '</tbody></table></div>';

      const tabBody = modal.body.querySelector('#profile-tab-body');
      tabBody.innerHTML = invoicesHtml;
      modal.body.querySelectorAll('[data-tab]').forEach((tab) => {
        tab.addEventListener('click', () => {
          modal.body.querySelectorAll('[data-tab]').forEach((t) => t.classList.remove('active'));
          tab.classList.add('active');
          tabBody.innerHTML = tab.dataset.tab === 'invoices' ? invoicesHtml : paymentsHtml;
        });
      });

      modal.body.querySelector('[data-pdf]').addEventListener('click', () => {
        BB.pdf({
          filename: 'billbuddy-statement-' + c.customerId + '.pdf',
          draw: (ctx, w) => {
            BB.doc.header(ctx, 'Statement', c.name, [
              { label: 'Customer', value: c.name },
              { label: 'Email', value: c.email },
              { label: 'Phone', value: c.phone || '—' },
              { label: 'Generated', value: new Date().toLocaleDateString('en-IN') }
            ]);
            BB.doc.sectionTitle(ctx, 'Invoice history', 180);
            BB.doc.row(ctx, 210, ['Invoice', 'Date', 'Status', 'Amount'], { bold: true, size: 11, color: '#64748B' });
            let y = 238;
            data.invoices.forEach((inv) => {
              BB.doc.row(ctx, y, [inv.invoiceNumber, BB.date(inv.invoiceDate), BB.statusLabel(inv.status), BB.money(inv.total)]);
              y += 24;
            });
            y += 14;
            BB.doc.totalsRow(ctx, y, 'Total billed', BB.money(data.billed), false); y += 22;
            BB.doc.totalsRow(ctx, y, 'Total received', BB.money(data.received), false); y += 22;
            BB.doc.totalsRow(ctx, y, 'Outstanding', BB.money(data.outstanding), true);
            BB.doc.footer(ctx, 'BillBuddy customer statement');
          }
        });
      });

      BB.icons(modal.root);
    } catch (err) {
      modal.body.innerHTML = '<div class="empty-state"><div class="empty-sub">' + BB.escape(err.message) + '</div></div>';
    }
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  let timer = null;
  document.getElementById('search').addEventListener('input', () => {
    clearTimeout(timer);
    timer = setTimeout(load, 260);
  });
  document.getElementById('sort').addEventListener('change', load);
  document.getElementById('add-btn').addEventListener('click', () => openForm(null));
  document.getElementById('export-btn').addEventListener('click', () => {
    BB.download('/customers/export?search=' + encodeURIComponent(document.getElementById('search').value.trim()),
      'billbuddy-customers.csv').catch((err) => BB.toast(err.message, 'error'));
  });

  load();
  if (BB.qs('new')) openForm(null);
})();
