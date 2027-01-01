/* ui-edit.js — change an invoice that is already saved.
   A saved line carries its own name, unit and rate, so editing one never
   reaches back into the item master: what is typed here belongs to this
   invoice alone. */
var UIEdit = (function () {
  'use strict';

  var working = null;      /* a copy, so Cancel really cancels */
  var host = null;         /* the lines container */
  var totalEl = null;
  var discountInput = null;

  function copyOf(inv) {
    return {
      id: inv.id,
      number: inv.number,
      date: inv.date,
      partyId: inv.partyId,
      discount: Fmt.num(inv.discount),
      status: inv.status,
      createdAt: inv.createdAt,
      lines: inv.lines.map(function (l) {
        return {
          name: l.name, unit: l.unit,
          qty: Fmt.num(l.qty), rate: Fmt.num(l.rate), amount: Fmt.num(l.amount),
          detail: l.detail || ''
        };
      })
    };
  }

  function subtotal() {
    return Fmt.round(working.lines.reduce(function (s, l) { return s + (l.amount > 0 ? l.amount : 0); }, 0), 2);
  }

  function total() {
    return Math.max(0, Fmt.round(subtotal() - Fmt.num(working.discount), 2));
  }

  function paintTotal() {
    if (totalEl) { totalEl.textContent = Fmt.money(total()); }
  }

  function valueOf(n) { return n ? Fmt.plain(n, 3) : ''; }

  function setVal(input, v) {
    if (!input || document.activeElement === input) { return; }
    input.value = valueOf(v);
  }

  /* ---------------- one editable line ---------------- */

  function lineRow(line) {
    var row = App.h('div', 'edline');

    var top = App.h('div', 'edline-top');
    var name = App.h('input', 'ed-name');
    name.type = 'text';
    name.value = line.name;
    name.placeholder = 'Item name';
    name.setAttribute('list', 'edNameList');
    top.appendChild(name);

    var kill = App.h('button', 'ed-kill', '✕');
    kill.type = 'button';
    kill.setAttribute('aria-label', 'Remove line');
    top.appendChild(kill);
    row.appendChild(top);

    var g1 = App.h('div', 'grid2');
    g1.appendChild(miniInput('Qty', 'ed-qty', valueOf(line.qty)));
    g1.appendChild(unitPicker(line.unit));
    row.appendChild(g1);

    var g2 = App.h('div', 'grid2 grid-next');
    g2.appendChild(miniInput('Rate', 'ed-rate', valueOf(line.rate)));
    g2.appendChild(miniInput('Amount', 'ed-amt', valueOf(line.amount)));
    row.appendChild(g2);

    var dw = App.h('label', 'detailwrap');
    dw.appendChild(App.h('span', '', 'Detail'));
    var detail = App.h('input', 'ed-detail');
    detail.type = 'text';
    detail.value = line.detail || '';
    detail.placeholder = 'optional';
    dw.appendChild(detail);
    row.appendChild(dw);

    /* the three numbers stay in step without anything re-rendering */
    function sync(e) {
      var t = e.target;
      var v = Fmt.num(t.value);
      if (t.classList.contains('ed-qty')) {
        line.qty = Fmt.round(v, 3);
        line.amount = Fmt.round(line.qty * line.rate, 2);
        setVal(row.querySelector('.ed-amt'), line.amount);
      } else if (t.classList.contains('ed-rate')) {
        line.rate = Fmt.round(v, 2);
        line.amount = Fmt.round(line.qty * line.rate, 2);
        setVal(row.querySelector('.ed-amt'), line.amount);
      } else if (t.classList.contains('ed-amt')) {
        line.amount = Fmt.round(v, 2);
        if (line.rate > 0) { line.qty = Fmt.round(line.amount / line.rate, 3); }
        setVal(row.querySelector('.ed-qty'), line.qty);
      } else if (t.classList.contains('ed-name')) {
        line.name = t.value;
        return;
      } else if (t.classList.contains('ed-detail')) {
        line.detail = t.value;
        return;
      } else if (t.classList.contains('ed-unit')) {
        line.unit = t.value;
        return;
      } else {
        return;
      }
      paintTotal();
    }

    row.addEventListener('input', sync);
    row.addEventListener('change', sync);

    kill.addEventListener('click', function () {
      var at = working.lines.indexOf(line);
      if (at >= 0) { working.lines.splice(at, 1); }
      if (row.parentNode) { row.parentNode.removeChild(row); }
      paintTotal();
    });

    return row;
  }

  function miniInput(label, cls, value) {
    var w = App.h('label', 'minif');
    w.appendChild(App.h('span', '', label));
    var i = App.h('input', cls + ' num');
    i.type = 'text';
    i.inputMode = 'decimal';
    i.autocomplete = 'off';
    i.value = value;
    w.appendChild(i);
    return w;
  }

  function unitPicker(unit) {
    var w = App.h('label', 'minif');
    w.appendChild(App.h('span', '', 'Unit'));
    var sel = App.h('select', 'ed-unit');
    Store.UNITS.forEach(function (u) {
      var o = document.createElement('option');
      o.value = u;
      o.textContent = u;
      sel.appendChild(o);
    });
    sel.value = Store.UNITS.indexOf(unit) >= 0 ? unit : 'kg';
    w.appendChild(sel);
    return w;
  }

  /* ---------------- the sheet ---------------- */

  function open(invoiceId) {
    var inv = State.invoiceById(invoiceId);
    if (!inv) { App.toast('That invoice is gone'); return; }
    working = copyOf(inv);

    var body = App.h('div');

    /* names already in the book, offered as you type */
    var list = document.createElement('datalist');
    list.id = 'edNameList';
    var seen = {};
    State.itemsSorted().forEach(function (it) {
      if (seen[it.name]) { return; }
      seen[it.name] = true;
      var o = document.createElement('option');
      o.value = it.name;
      list.appendChild(o);
    });
    body.appendChild(list);

    var band = App.h('div', 'band');

    var numRow = App.h('div', 'frow');
    numRow.appendChild(App.h('span', 'flabel', 'Invoice no.'));
    var number = App.h('input', 'finput num');
    number.type = 'text';
    number.value = working.number;
    number.addEventListener('input', function () { working.number = number.value; });
    numRow.appendChild(number);
    band.appendChild(numRow);

    var dateRow = App.h('div', 'frow');
    dateRow.appendChild(App.h('span', 'flabel', 'Date'));
    var date = App.h('input', 'finput num');
    date.type = 'date';
    date.value = working.date;
    date.addEventListener('change', function () { working.date = date.value || working.date; });
    dateRow.appendChild(date);
    band.appendChild(dateRow);

    var partyRow = App.h('div', 'frow');
    partyRow.appendChild(App.h('span', 'flabel', 'Bill to'));
    var party = App.h('select', 'finput');
    var cash = document.createElement('option');
    cash.value = '';
    cash.textContent = 'Cash Customer';
    party.appendChild(cash);
    State.partiesSorted().forEach(function (p) {
      var o = document.createElement('option');
      o.value = p.id;
      o.textContent = p.name;
      party.appendChild(o);
    });
    party.value = working.partyId || '';
    party.addEventListener('change', function () { working.partyId = party.value || null; });
    partyRow.appendChild(party);
    band.appendChild(partyRow);
    body.appendChild(band);

    body.appendChild(App.h('div', 'sechead', 'Lines'));

    host = App.h('div', 'edlines');
    working.lines.forEach(function (l) { host.appendChild(lineRow(l)); });
    body.appendChild(host);

    var add = App.h('button', 'addrow');
    add.type = 'button';
    add.appendChild(App.h('span', 'plus', '+'));
    add.appendChild(document.createTextNode(' Add line'));
    add.addEventListener('click', function () {
      var line = { name: '', unit: 'kg', qty: 0, rate: 0, amount: 0, detail: '' };
      working.lines.push(line);
      var row = lineRow(line);
      host.appendChild(row);
      row.querySelector('.ed-name').focus();
      row.scrollIntoView({ block: 'center' });
    });
    body.appendChild(add);

    var discWrap = App.h('div', 'formrow');
    discWrap.appendChild(App.h('span', 'lab', 'Discount'));
    discountInput = App.h('input', 'num');
    discountInput.type = 'text';
    discountInput.inputMode = 'decimal';
    discountInput.value = working.discount ? Fmt.plain(working.discount, 2) : '';
    discountInput.placeholder = '0';
    discountInput.addEventListener('input', function () {
      working.discount = Math.max(0, Math.min(Fmt.num(discountInput.value), subtotal()));
      paintTotal();
    });
    discWrap.appendChild(discountInput);
    body.appendChild(discWrap);

    var totalRow = App.h('div', 'rvtotal');
    totalRow.appendChild(App.h('span', '', 'Total'));
    totalEl = App.h('b', 'num', Fmt.money(total()));
    totalRow.appendChild(totalEl);
    body.appendChild(totalRow);

    var seg = App.h('div', 'seg');
    var bRecv = App.h('button', '', 'Cash received');
    var bAcct = App.h('button', '', 'On account');
    bRecv.type = 'button'; bAcct.type = 'button';
    function paintStatus() {
      bRecv.classList.toggle('is-on', working.status !== 'on-account');
      bAcct.classList.toggle('is-on', working.status === 'on-account');
    }
    bRecv.addEventListener('click', function () { working.status = 'received'; paintStatus(); });
    bAcct.addEventListener('click', function () { working.status = 'on-account'; paintStatus(); });
    seg.appendChild(bRecv); seg.appendChild(bAcct);
    paintStatus();
    body.appendChild(seg);

    body.appendChild(App.h('p', 'sheetnote',
      'Payment status is kept in Records only. It is never printed on the invoice.'));

    var pad = App.h('div', 'actionpad two');
    var cancel = App.h('button', 'btn btn-ghost', 'Cancel');
    cancel.type = 'button';
    cancel.addEventListener('click', App.sheet.close);
    var save = App.h('button', 'btn btn-solid', 'Save changes');
    save.type = 'button';
    save.addEventListener('click', commit);
    pad.appendChild(cancel);
    pad.appendChild(save);
    body.appendChild(pad);

    App.sheet.open('Edit invoice', body);
  }

  function commit() {
    var lines = working.lines
      .filter(function (l) { return String(l.name).trim() && l.amount > 0; })
      .map(function (l) {
        return {
          name: String(l.name).trim(),
          unit: Store.UNITS.indexOf(l.unit) >= 0 ? l.unit : 'kg',
          qty: Fmt.round(l.qty, 3),
          rate: Fmt.round(l.rate, 2),
          amount: Fmt.round(l.amount, 2),
          detail: String(l.detail || '').trim()
        };
      });

    if (!lines.length) {
      App.toast('An invoice needs at least one line with an amount');
      return;
    }

    var sub = lines.reduce(function (s, l) { return s + l.amount; }, 0);
    var discount = Math.min(Fmt.num(working.discount), sub);

    var saved = State.updateInvoice(working.id, {
      number: String(working.number || '').trim() || working.number,
      date: working.date,
      partyId: working.partyId || null,
      lines: lines,
      discount: Fmt.round(discount, 2),
      total: Fmt.round(sub - discount, 2),
      status: working.status === 'on-account' ? 'on-account' : 'received'
    });
    if (!saved) { App.toast('That invoice is gone'); return; }

    App.sheet.close();
    UIRecords.refresh();
    UIParties.refresh();
    App.toast('Invoice ' + saved.number + ' updated');
    Invoice.open(saved.id);
  }

  return { open: open };
})();
