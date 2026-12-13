/* Profile page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'profile',
    title: 'My profile',
    subtitle: 'Personal and business details'
  });
  if (!shell) return;

  const personal = document.getElementById('personal-form');
  const business = document.getElementById('business-form');
  const password = document.getElementById('password-form');
  let user = null;

  async function load() {
    try {
      user = await BB.api('/profile');
      BB.user = Object.assign({}, BB.user, user);
      fill();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function fill() {
    personal.fullName.value = user.name || '';
    personal.email.value = user.email || '';
    personal.phone.value = user.phone || '';
    personal.username.value = user.username || '';
    personal.address.value = user.address || '';

    business.businessName.value = user.businessName || '';
    business.businessAddress.value = user.businessAddress || '';
    business.businessPhone.value = user.businessPhone || '';
    business.businessEmail.value = user.businessEmail || '';
    business.gstNumber.value = user.gstNumber || '';

    paint();
  }

  function paint() {
    const name = personal.fullName.value.trim() || user.name || user.username;
    document.getElementById('avatar').textContent = BB.initials(name);
    document.getElementById('avatar').style.background = BB.avatarColor(name);
    document.getElementById('display-name').textContent = name;
    document.getElementById('display-email').textContent = personal.email.value || user.email || '';
    document.getElementById('username').textContent = user.username || '—';
    document.getElementById('created').textContent = user.createdAt ? BB.date(String(user.createdAt).slice(0, 10)) : '—';
    document.getElementById('last-login').textContent = user.lastLoginAt
      ? BB.dateTime(String(user.lastLoginAt).slice(0, 16)) : 'This session';
    document.getElementById('theme-badge').textContent =
      (BB.currentTheme() === 'light' ? 'Light' : 'Dark') + ' theme';
    BB.icons();
  }

  personal.fullName.addEventListener('input', paint);

  /* ------------------------------------------------------------------ */
  /* Save profile                                                        */
  /* ------------------------------------------------------------------ */

  document.getElementById('save-btn').addEventListener('click', async (e) => {
    const btn = e.currentTarget;
    const payload = {
      fullName: personal.fullName.value.trim(),
      email: personal.email.value.trim(),
      phone: personal.phone.value.trim(),
      address: personal.address.value.trim(),
      businessName: business.businessName.value.trim(),
      businessAddress: business.businessAddress.value.trim(),
      businessPhone: business.businessPhone.value.trim(),
      businessEmail: business.businessEmail.value.trim(),
      gstNumber: business.gstNumber.value.trim()
    };
    if (!payload.fullName) {
      BB.toast('Your full name is required.', 'warning');
      return;
    }
    if (!payload.email) {
      BB.toast('Your email is required.', 'warning');
      return;
    }
    if (payload.phone && !/^[6-9]\d{9}$/.test(payload.phone)) {
      BB.toast('Enter a valid 10-digit Indian mobile number.', 'warning');
      return;
    }
    if (payload.businessPhone && !/^[6-9]\d{9}$/.test(payload.businessPhone)) {
      BB.toast('Enter a valid 10-digit business phone number.', 'warning');
      return;
    }
    if (payload.gstNumber && !/^[0-9A-Za-z]{15}$/.test(payload.gstNumber)) {
      BB.toast('A GSTIN must be exactly 15 characters.', 'warning');
      return;
    }

    btn.disabled = true;
    try {
      user = await BB.api('/profile', { method: 'PUT', body: payload });
      BB.user = Object.assign({}, BB.user, user);
      fill();
      BB.toast('Profile saved. It is stored in MySQL and used on new invoices.', 'success');
    } catch (err) {
      BB.toast(err.message, 'error');
    } finally {
      btn.disabled = false;
    }
  });

  document.getElementById('reload-btn').addEventListener('click', load);

  /* ------------------------------------------------------------------ */
  /* Change password                                                     */
  /* ------------------------------------------------------------------ */

  password.addEventListener('submit', async (e) => {
    e.preventDefault();
    const payload = {
      currentPassword: password.currentPassword.value,
      newPassword: password.newPassword.value,
      confirmPassword: password.confirmPassword.value
    };
    if (!payload.currentPassword || !payload.newPassword || !payload.confirmPassword) {
      BB.toast('Complete all three password fields.', 'warning');
      return;
    }
    if (payload.newPassword !== payload.confirmPassword) {
      BB.toast('The new passwords do not match.', 'warning');
      return;
    }
    if (payload.newPassword.length < 8) {
      BB.toast('The new password must be at least 8 characters.', 'warning');
      return;
    }
    if (payload.newPassword === payload.currentPassword) {
      BB.toast('Choose a password different from the current one.', 'warning');
      return;
    }
    const btn = password.querySelector('button[type="submit"]');
    btn.disabled = true;
    try {
      const res = await BB.api('/auth/change-password', { method: 'POST', body: payload });
      BB.toast(res.message || 'Password updated.', 'success');
      password.reset();
    } catch (err) {
      BB.toast(err.message, 'error');
    } finally {
      btn.disabled = false;
    }
  });

  await load();
})();
