/* Categories page controller */
(async function () {
  'use strict';

  const shell = await BB.shell({
    active: 'categories',
    title: 'Categories',
    subtitle: 'Organise income and expenses'
  });
  if (!shell) return;

  const PALETTE = ['#7C5CFC', '#A78BFA', '#22C55E', '#F59E0B', '#F87171', '#38BDF8',
    '#14B8A6', '#EC4899', '#8B5CF6', '#F97316', '#64748B', '#84CC16'];

  const ICONS = ['tag', 'shopping-bag', 'shopping-cart', 'home', 'car', 'utensils', 'coffee',
    'zap', 'wifi', 'phone', 'heart-pulse', 'graduation-cap', 'plane', 'gift', 'fuel',
    'dumbbell', 'music', 'film', 'book-open', 'briefcase', 'laptop', 'trending-up',
    'wallet', 'banknote', 'building-2', 'hand-coins', 'piggy-bank', 'receipt', 'percent', 'award'];

  let categories = [];
  let filter = 'all';

  async function load() {
    try {
      const data = await BB.api('/categories?withStats=true');
      categories = data.categories || [];
      render();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  function render() {
    const income = categories.filter((c) => c.type === 'INCOME');
    const expense = categories.filter((c) => c.type === 'EXPENSE');
    const used = categories.filter((c) => Number(c.transactionCount) > 0);
    const mostUsed = used.slice().sort((a, b) => Number(b.transactionCount) - Number(a.transactionCount))[0];

    document.getElementById('stats').innerHTML =
      '<div><div class="label">Categories</div><div class="value">' + categories.length + '</div></div>' +
      '<div><div class="label">Income categories</div><div class="value">' + income.length + '</div></div>' +
      '<div><div class="label">Expense categories</div><div class="value">' + expense.length + '</div></div>' +
      '<div><div class="label">Most used</div><div class="value" style="font-size:13px">' +
        (mostUsed ? BB.escape(mostUsed.name) + ' · ' + mostUsed.transactionCount : '—') + '</div></div>';

    const sections = [];
    if (filter === 'all' || filter === 'EXPENSE') sections.push(section('Expense categories', expense, 'trending-down', '#F87171'));
    if (filter === 'all' || filter === 'INCOME') sections.push(section('Income categories', income, 'trending-up', '#22C55E'));
    document.getElementById('sections').innerHTML = sections.join('');
    bindCards();
    BB.icons();
  }

  function section(title, list, icon, color) {
    const total = list.reduce((sum, c) => sum + Number(c.totalAmount || 0), 0);
    return '<div class="card mb-16">' +
      '<div class="card-head">' +
        '<div class="flex gap-10">' +
          '<span class="kpi-icon" style="background:' + BB.hexToRgba(color, .12) + '">' +
            '<i data-lucide="' + icon + '" style="color:' + color + '"></i></span>' +
          '<div><div class="card-title">' + title + '</div>' +
          '<div class="card-sub">' + list.length + ' categor' + (list.length === 1 ? 'y' : 'ies') +
            ' · ' + BB.money(total) + ' recorded</div></div>' +
        '</div>' +
        '<button class="btn btn-sm no-print" data-add="' + (title.startsWith('Income') ? 'INCOME' : 'EXPENSE') + '">' +
          '<i data-lucide="plus"></i> Add</button>' +
      '</div>' +
      (list.length ? '<div class="grid grid-3">' + list.map(card).join('') + '</div>'
        : '<div class="empty-state" style="padding:26px"><div class="empty-icon"><i data-lucide="tags"></i></div>' +
          '<div class="empty-title">No categories yet</div>' +
          '<div class="empty-sub">Add one to start recording ' + (title.startsWith('Income') ? 'income' : 'expenses') + '.</div></div>') +
    '</div>';
  }

  function card(c) {
    const color = c.color || '#7C5CFC';
    const icon = c.icon || 'tag';
    return '<div class="card tight" data-card="' + c.categoryId + '" style="position:relative;overflow:hidden">' +
      '<span style="position:absolute;inset:0 auto 0 0;width:3px;background:' + color + '"></span>' +
      '<div class="flex-between" style="align-items:flex-start">' +
        '<div class="flex gap-10" style="min-width:0">' +
          '<span class="kpi-icon" style="background:' + BB.hexToRgba(color, .14) + ';flex:0 0 auto">' +
            '<i data-lucide="' + BB.escape(icon) + '" style="color:' + color + '"></i></span>' +
          '<div style="min-width:0"><div class="list-title">' + BB.escape(c.name) + '</div>' +
            '<div class="list-sub">' + (c.transactionCount || 0) + ' transaction' +
              (Number(c.transactionCount) === 1 ? '' : 's') + '</div></div>' +
        '</div>' +
        '<div class="row-actions" style="opacity:1">' +
          '<button class="btn btn-sm btn-ghost" data-edit title="Edit"><i data-lucide="pencil"></i></button>' +
          '<button class="btn btn-sm btn-ghost" data-delete title="Delete"><i data-lucide="trash-2"></i></button>' +
        '</div>' +
      '</div>' +
      '<div class="flex-between mt-16">' +
        '<span class="badge ' + (c.type === 'INCOME' ? 'badge-income' : 'badge-expense') + '">' + c.type + '</span>' +
        '<span class="mono" style="font-size:13px;font-weight:600">' + (c.totalFormatted || BB.money(0)) + '</span>' +
      '</div>' +
    '</div>';
  }

  function bindCards() {
    document.querySelectorAll('[data-add]').forEach((btn) =>
      btn.addEventListener('click', () => openForm(null, btn.dataset.add)));
    document.querySelectorAll('[data-card]').forEach((el) => {
      const id = Number(el.dataset.card);
      const category = categories.find((c) => c.categoryId === id);
      el.querySelector('[data-edit]').addEventListener('click', () => openForm(category));
      el.querySelector('[data-delete]').addEventListener('click', () => remove(category));
    });
  }

  /* ------------------------------------------------------------------ */
  /* Form                                                                */
  /* ------------------------------------------------------------------ */

  function openForm(category, presetType) {
    const editing = !!category;
    const c = category || {
      name: '', type: presetType || 'EXPENSE', color: PALETTE[0], icon: 'tag'
    };
    let selectedColor = c.color || '#7C5CFC';
    let selectedIcon = c.icon || 'tag';

    const body = document.createElement('div');
    body.innerHTML =
      '<form id="category-form" class="form-grid" novalidate>' +
        '<div class="field span-2"><label>Name</label>' +
          '<input class="input" name="name" maxlength="60" value="' + BB.escape(c.name) + '" placeholder="Groceries" required></div>' +
        '<div class="field span-2"><label>Type</label>' +
          '<div class="segmented" data-type-group style="width:100%">' +
            '<button type="button" data-type="EXPENSE" style="flex:1" class="' + (c.type !== 'INCOME' ? 'active' : '') + '">Expense</button>' +
            '<button type="button" data-type="INCOME" style="flex:1" class="' + (c.type === 'INCOME' ? 'active' : '') + '">Income</button>' +
          '</div></div>' +
        '<div class="field span-2"><label>Colour</label>' +
          '<div class="flex wrap gap-10" data-swatches>' +
            PALETTE.map((hex) =>
              '<button type="button" data-color="' + hex + '" aria-label="' + hex + '" ' +
                'style="width:26px;height:26px;border-radius:8px;border:2px solid ' +
                (hex === selectedColor ? '#fff' : 'transparent') + ';background:' + hex + ';cursor:pointer"></button>').join('') +
          '</div>' +
          '<div class="flex gap-10 mt-8"><input type="color" name="color" value="' + BB.escape(selectedColor) + '" ' +
            'style="width:44px;height:34px;border:1px solid var(--border);border-radius:8px;background:var(--input);padding:2px">' +
            '<input class="input" name="colorText" value="' + BB.escape(selectedColor) + '" maxlength="7" style="width:120px"></div>' +
        '</div>' +
        '<div class="field span-2"><label>Icon</label>' +
          '<div class="flex wrap gap-6" data-icons style="max-height:150px;overflow:auto">' +
            ICONS.map((icon) =>
              '<button type="button" data-icon="' + icon + '" aria-label="' + icon + '" ' +
                'style="width:34px;height:34px;border-radius:9px;border:1px solid ' +
                (icon === selectedIcon ? 'var(--primary)' : 'var(--border)') + ';background:' +
                (icon === selectedIcon ? 'rgba(124,92,252,.16)' : 'var(--input)') + ';display:grid;place-items:center;cursor:pointer">' +
                '<i data-lucide="' + icon + '" style="width:16px;height:16px"></i></button>').join('') +
          '</div></div>' +
      '</form>';

    let chosenType = c.type || 'EXPENSE';
    body.querySelectorAll('[data-type]').forEach((btn) => {
      btn.addEventListener('click', () => {
        chosenType = btn.dataset.type;
        body.querySelectorAll('[data-type]').forEach((b) => b.classList.toggle('active', b === btn));
      });
    });
    body.querySelectorAll('[data-color]').forEach((swatch) => {
      swatch.addEventListener('click', () => {
        selectedColor = swatch.dataset.color;
        body.querySelector('[name="color"]').value = selectedColor;
        body.querySelector('[name="colorText"]').value = selectedColor;
        body.querySelectorAll('[data-color]').forEach((s) => {
          s.style.borderColor = s.dataset.color === selectedColor ? '#fff' : 'transparent';
        });
      });
    });
    body.querySelector('[name="color"]').addEventListener('input', (e) => {
      selectedColor = e.target.value;
      body.querySelector('[name="colorText"]').value = selectedColor;
    });
    body.querySelector('[name="colorText"]').addEventListener('input', (e) => {
      if (/^#[0-9A-Fa-f]{6}$/.test(e.target.value)) {
        selectedColor = e.target.value;
        body.querySelector('[name="color"]').value = selectedColor;
      }
    });
    body.querySelectorAll('[data-icon]').forEach((btn) => {
      btn.addEventListener('click', () => {
        selectedIcon = btn.dataset.icon;
        body.querySelectorAll('[data-icon]').forEach((b) => {
          const on = b.dataset.icon === selectedIcon;
          b.style.borderColor = on ? 'var(--primary)' : 'var(--border)';
          b.style.background = on ? 'rgba(124,92,252,.16)' : 'var(--input)';
        });
      });
    });

    const modal = BB.modal({
      title: editing ? 'Edit category' : 'Add category',
      subtitle: 'Colours and icons are used across charts and lists.',
      body
    });
    BB.icons(body);

    const footer = document.createElement('div');
    footer.className = 'flex gap-10';
    footer.innerHTML =
      '<button class="btn" data-cancel>Cancel</button>' +
      '<button class="btn btn-primary" data-save>' + (editing ? 'Save changes' : 'Add category') + '</button>';
    modal.root.querySelector('.modal-foot').appendChild(footer);
    footer.querySelector('[data-cancel]').onclick = modal.close;

    footer.querySelector('[data-save]').onclick = async () => {
      const name = body.querySelector('[name="name"]').value.trim();
      if (!name) {
        BB.toast('Enter a category name.', 'warning');
        return;
      }
      const payload = {
        name: name,
        type: chosenType,
        color: selectedColor,
        icon: selectedIcon
      };
      const btn = footer.querySelector('[data-save]');
      btn.disabled = true;
      try {
        if (editing) {
          await BB.api('/categories/' + category.categoryId, { method: 'PUT', body: payload });
          BB.toast('Category updated.', 'success');
        } else {
          await BB.api('/categories', { method: 'POST', body: payload });
          BB.toast('Category added.', 'success');
        }
        modal.close();
        load();
      } catch (err) {
        BB.toast(err.message, 'error');
        btn.disabled = false;
      }
    };

    setTimeout(() => body.querySelector('[name="name"]').focus(), 60);
  }

  async function remove(category) {
    const ok = await BB.confirm({
      title: 'Delete category?',
      message: 'Delete "' + category.name + '"? Categories already used by transactions are protected, so your history stays intact.',
      confirmLabel: 'Delete'
    });
    if (!ok) return;
    try {
      await BB.api('/categories/' + category.categoryId, { method: 'DELETE' });
      BB.toast('Category deleted.', 'success');
      load();
    } catch (err) {
      BB.toast(err.message, 'error');
    }
  }

  /* ------------------------------------------------------------------ */
  /* Events                                                              */
  /* ------------------------------------------------------------------ */

  document.getElementById('add-btn').addEventListener('click', () => openForm(null));
  document.querySelectorAll('[data-filter]').forEach((tab) => {
    tab.addEventListener('click', () => {
      document.querySelectorAll('[data-filter]').forEach((t) => t.classList.remove('active'));
      tab.classList.add('active');
      filter = tab.dataset.filter;
      render();
    });
  });

  await load();
})();
