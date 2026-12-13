/* Settings page controller — every value here persists to MySQL via /api/settings */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'settings',
    title: 'Settings',
    subtitle: 'Appearance, invoice defaults and reminders'
  });
  if (!shell) return;

  const els = {
    currency: document.getElementById('currency'),
    prefix: document.getElementById('invoice-prefix'),
    prefixPreview: document.getElementById('prefix-preview'),
    notes: document.getElementById('invoice-notes'),
    notifyEmail: document.getElementById('notify-email'),
    notifyDays: document.getElementById('notify-days'),
    accountName: document.getElementById('account-name'),
    accountUsername: document.getElementById('account-username'),
    timezone: document.getElementById('timezone'),
    savedNote: document.getElementById('saved-note')
  };

  let user = null;
  let themeChoice = 'dark';

  /* ------------------------------------------------------------------ */
  /* Load                                                                */
  /* ------------------------------------------------------------------ */

  async function load() {
    try {
      user = await BB.api('/settings');
      BB.user = Object.assign({}, BB.user, user);
      fill();
      document.getElementById('saved-note').textContent = '';
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function fill() {
    themeChoice = ['dark', 'light', 'system'].includes(user.theme) ? user.theme : 'dark';
    markTheme(themeChoice);
    BB.applyTheme(themeChoice);

    els.currency.value = user.currency || 'INR';
    els.prefix.value = user.invoicePrefix || 'INV';
    els.notes.value = user.invoiceNotes || '';
    els.notifyEmail.checked = !!user.notifyEmail;
    els.notifyDays.value = user.notifyDueDays == null ? 7 : user.notifyDueDays;

    els.accountName.textContent = user.name || user.username || '—';
    els.accountUsername.textContent = user.username || '—';

    try {
      els.timezone.textContent = Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Kolkata';
    } catch (e) {
      els.timezone.textContent = 'Asia/Kolkata';
    }

    updatePrefixPreview();
    BB.icons();
  }

  function markTheme(value) {
    document.querySelectorAll('[data-theme-option]').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.themeOption === value);
    });
  }

  let previewTimer = null;
  function updatePrefixPreview() {
    const prefix = (els.prefix.value || 'INV').trim().toUpperCase() || 'INV';
    els.prefixPreview.textContent = prefix + '-0001';
    clearTimeout(previewTimer);
    if (!/^[A-Z0-9]{2,5}$/.test(prefix)) return;
    previewTimer = setTimeout(async () => {
      try {
        const next = await BB.api('/invoices/next-number?prefix=' + encodeURIComponent(prefix));
        if (next && next.invoiceNumber) els.prefixPreview.textContent = next.invoiceNumber;
      } catch (err) { /* preview only */ }
    }, 260);
  }

  /* ------------------------------------------------------------------ */
  /* Theme — applies instantly, saves immediately                        */
  /* ------------------------------------------------------------------ */

  document.querySelectorAll('[data-theme-option]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const value = btn.dataset.themeOption;
      themeChoice = value;
      markTheme(value);
      BB.applyTheme(value);
      if (BB.user) BB.user.theme = value;
      try {
        await BB.api('/profile/theme', { method: 'PUT', body: { theme: value } });
        BB.toast(value === 'system'
          ? 'Following your system appearance.'
          : value.charAt(0).toUpperCase() + value.slice(1) + ' theme saved.', 'success');
      } catch (err) {
        BB.toast(err.message, 'error');
      }
    });
  });

  /* ------------------------------------------------------------------ */
  /* Save                                                                */
  /* ------------------------------------------------------------------ */

  async function save(button) {
    const prefix = (els.prefix.value || '').trim().toUpperCase();
    const days = Number(els.notifyDays.value);

    if (!/^[A-Z0-9]{2,5}$/.test(prefix)) {
      BB.toast('The invoice prefix must be 2–5 letters or digits, for example INV.', 'warning');
      els.prefix.focus();
      return;
    }
    if (!Number.isInteger(days) || days < 0 || days > 60) {
      BB.toast('Reminder lead time must be a whole number between 0 and 60 days.', 'warning');
      els.notifyDays.focus();
      return;
    }

    if (button) button.disabled = true;
    try {
      user = await BB.api('/settings', {
        method: 'PUT',
        body: {
          currency: 'INR',
          theme: themeChoice,
          invoicePrefix: prefix,
          invoiceNotes: els.notes.value.trim(),
          notifyEmail: els.notifyEmail.checked,
          notifyDueDays: days
        }
      });
      BB.user = Object.assign({}, BB.user, user);
      fill();
      els.savedNote.textContent = 'Saved just now · stored in MySQL';
      BB.toast('Settings saved.', 'success');
    } catch (err) {
      BB.toast(err.message, 'error');
    } finally {
      if (button) button.disabled = false;
    }
  }

  document.getElementById('save-btn').addEventListener('click', (e) => save(e.currentTarget));
  document.getElementById('save-btn-2').addEventListener('click', (e) => save(e.currentTarget));
  document.getElementById('reload-btn').addEventListener('click', load);

  els.prefix.addEventListener('input', () => {
    els.prefix.value = els.prefix.value.toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 5);
    updatePrefixPreview();
  });

  /* ------------------------------------------------------------------ */
  /* Exports and session                                                 */
  /* ------------------------------------------------------------------ */

  document.getElementById('export-transactions').addEventListener('click', () => {
    BB.download('/transactions/export', 'billbuddy-transactions.csv')
      .catch((err) => BB.toast(err.message, 'error'));
  });

  document.getElementById('export-customers').addEventListener('click', () => {
    BB.download('/customers/export', 'billbuddy-customers.csv')
      .catch((err) => BB.toast(err.message, 'error'));
  });

  document.getElementById('logout-btn').addEventListener('click', async () => {
    const ok = await BB.confirm({
      title: 'Sign out?',
      message: 'Your data stays in the database. You can sign back in at any time.',
      confirmLabel: 'Sign out'
    });
    if (!ok) return;
    try {
      await BB.api('/auth/logout', { method: 'POST' });
    } catch (err) { /* the redirect is what matters */ }
    window.location.href = '/login.html';
  });

  await load();
})();
