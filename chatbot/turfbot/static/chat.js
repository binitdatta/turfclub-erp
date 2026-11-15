/* TurfBot chat client: streams answers from POST /api/chat (Server-Sent Events over fetch). */
(function () {
  'use strict';

  var state = { conversationId: null, busy: false };
  var $messages = document.getElementById('messages');
  var $welcome = document.getElementById('welcome');
  var $form = document.getElementById('chatForm');
  var $question = document.getElementById('question');
  var $send = document.getElementById('sendBtn');
  var $list = document.getElementById('conversationList');

  var TOOL_LABELS = {
    race_card: 'Race card', find_meetings: 'Race meetings', get_race: 'Race', race_results: 'Race results',
    outstanding_payables: 'Outstanding payables', ap_invoices: 'Supplier invoices', get_ap_invoice: 'Supplier invoice',
    ap_ageing: 'Payables ageing', items_below_reorder: 'Items below reorder point', find_items: 'Stock items',
    stock_on_hand: 'Stock on hand', party_change_history: 'Party change history', audit_events: 'Audit trail',
    search_parties: 'Party search', get_party: 'Party', customer_balance: 'Customer balance', ar_invoices: 'Customer invoices',
    ar_ageing: 'Receivables ageing', cash_position: 'Cash position', bank_transactions: 'Bank transactions',
    search_horses: 'Horse search', get_horse: 'Horse', horse_ownership: 'Ownership', horse_eligibility: 'Eligibility',
    trial_balance: 'Trial balance', gl_accounts: 'Chart of accounts', search_members: 'Member search',
    member_standing: 'Member standing', purchase_orders: 'Purchase orders', list_suppliers: 'Suppliers'
  };

  function el(tag, cls, html) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (html != null) e.innerHTML = html;
    return e;
  }

  function scrollDown() { $messages.scrollTop = $messages.scrollHeight; }

  function hideWelcome() { if ($welcome) { $welcome.remove(); $welcome = null; } }

  function argsText(args) {
    var parts = [];
    Object.keys(args || {}).forEach(function (k) {
      var v = args[k];
      if (v !== null && v !== '' && v !== undefined) parts.push(k + ': ' + (typeof v === 'object' ? JSON.stringify(v) : v));
    });
    return parts.join(', ');
  }

  function toolChip(t) {
    var chip = el('div', 'tc-tool tc-tool-running');
    chip.dataset.id = t.id || t.toolCallId;
    var label = TOOL_LABELS[t.name] || t.name.replace(/_/g, ' ');
    chip.innerHTML = '<span class="tc-tool-icon"><span class="spinner-border spinner-border-sm"></span></span>' +
      '<span class="tc-tool-name">' + TurfMarkdown.escape(label) + '</span>' +
      (t.module ? '<span class="badge tc-module-badge">' + TurfMarkdown.escape(t.module) + '</span>' : '') +
      '<span class="tc-tool-args">' + TurfMarkdown.escape(argsText(t.args)) + '</span>' +
      '<span class="tc-tool-meta"></span>';
    return chip;
  }

  function finishChip(chip, t) {
    chip.classList.remove('tc-tool-running');
    chip.classList.add('tc-tool-' + String(t.status).toLowerCase());
    var icon = { OK: 'bi-check-circle-fill', DENIED: 'bi-shield-lock-fill', ERROR: 'bi-exclamation-triangle-fill' }[t.status] || 'bi-dot';
    chip.querySelector('.tc-tool-icon').innerHTML = '<i class="bi ' + icon + '"></i>';
    var meta = [];
    if (t.status === 'OK' && t.rows != null) meta.push(t.rows + ' row' + (t.rows === 1 ? '' : 's') + (t.truncated ? ' (cut)' : ''));
    if (t.status === 'DENIED') meta.push('not in your roles');
    if (t.status === 'ERROR' && t.error) meta.push(t.error.length > 90 ? t.error.slice(0, 90) + '…' : t.error);
    if (t.ms != null) meta.push(t.ms + ' ms');
    var html = TurfMarkdown.escape(meta.join(' · '));
    if (t.status === 'OK' && t.toolCallId && t.rows) {
      html += ' <a class="btn btn-sm btn-excel py-0 px-1 ms-1" title="Download these rows as Excel" href="/api/tool-calls/' +
        t.toolCallId + '/export.xlsx"><i class="bi bi-file-earmark-excel me-1"></i>Excel</a>';
    }
    chip.querySelector('.tc-tool-meta').innerHTML = html;
  }

  function addUser(text) {
    hideWelcome();
    var row = el('div', 'tc-row tc-row-user');
    var bubble = el('div', 'tc-bubble tc-bubble-user');
    bubble.textContent = text;
    row.appendChild(bubble);
    $messages.appendChild(row);
    scrollDown();
  }

  function addAssistant() {
    hideWelcome();
    var row = el('div', 'tc-row tc-row-bot');
    row.appendChild(el('div', 'tc-avatar', '<i class="bi bi-robot"></i>'));
    var bubble = el('div', 'tc-bubble tc-bubble-bot');
    var tools = el('div', 'tc-tools');
    var notes = el('div', 'tc-notes');
    var body = el('div', 'tc-md');
    var foot = el('div', 'tc-foot');
    bubble.appendChild(notes); bubble.appendChild(tools); bubble.appendChild(body); bubble.appendChild(foot);
    row.appendChild(bubble);
    $messages.appendChild(row);
    scrollDown();
    return { bubble: bubble, tools: tools, notes: notes, body: body, foot: foot, text: '', chips: {}, pending: false };
  }

  function paint(view) {
    if (view.pending) return;
    view.pending = true;
    requestAnimationFrame(function () {
      view.pending = false;
      view.body.innerHTML = TurfMarkdown.render(view.text) + (state.busy ? '<span class="tc-caret"></span>' : '');
      scrollDown();
    });
  }

  function addConversationLink(id, title) {
    var none = document.getElementById('noConversations');
    if (none) none.remove();
    var existing = $list.querySelector('li[data-id="' + id + '"]');
    if (existing) { $list.prepend(existing); markActive(id); return; }
    var li = el('li');
    li.dataset.id = id;
    li.innerHTML = '<a href="#" class="tc-conv" data-id="' + id + '"></a>' +
      '<button class="btn btn-link btn-sm tc-archive" data-id="' + id + '" title="Archive"><i class="bi bi-archive"></i></button>';
    li.querySelector('a').textContent = title;
    li.querySelector('a').title = title;
    $list.prepend(li);
    markActive(id);
  }

  function markActive(id) {
    $list.querySelectorAll('.tc-conv').forEach(function (a) { a.classList.toggle('active', String(a.dataset.id) === String(id)); });
  }

  function setBusy(b) {
    state.busy = b;
    $send.disabled = b;
    $send.innerHTML = b ? '<span class="spinner-border spinner-border-sm"></span>' : '<i class="bi bi-send-fill"></i>';
  }

  function parseSse(buffer, onEvent) {
    var idx;
    while ((idx = buffer.indexOf('\n\n')) >= 0) {
      var raw = buffer.slice(0, idx);
      buffer = buffer.slice(idx + 2);
      var ev = 'message', data = [];
      raw.split('\n').forEach(function (line) {
        if (line.indexOf('event:') === 0) ev = line.slice(6).trim();
        else if (line.indexOf('data:') === 0) data.push(line.slice(5).replace(/^ /, ''));
      });
      if (data.length) {
        try { onEvent(ev, JSON.parse(data.join('\n'))); } catch (e) { console.error('Bad event', ev, e); }
      }
    }
    return buffer;
  }

  function ask(text) {
    if (state.busy || !text.trim()) return;
    addUser(text);
    var view = addAssistant();
    setBusy(true);
    paint(view);

    fetch('/api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Accept': 'text/event-stream' },
      body: JSON.stringify({ message: text, conversation_id: state.conversationId })
    }).then(function (resp) {
      if (resp.status === 401) { window.location = '/login?next=/chat'; return; }
      if (!resp.ok || !resp.body) {
        return resp.json().catch(function () { return {}; }).then(function (b) {
          throw new Error(b.message || ('HTTP ' + resp.status));
        });
      }
      var reader = resp.body.getReader();
      var decoder = new TextDecoder();
      var buffer = '';
      function pump() {
        return reader.read().then(function (r) {
          if (r.done) return;
          buffer = parseSse(buffer + decoder.decode(r.value, { stream: true }), function (ev, d) { handle(view, ev, d); });
          return pump();
        });
      }
      return pump();
    }).catch(function (err) {
      view.foot.innerHTML = '<div class="alert alert-danger py-1 px-2 small mb-0"><i class="bi bi-x-octagon me-1"></i>' +
        TurfMarkdown.escape(err.message) + '</div>';
    }).then(function () {
      setBusy(false);
      paint(view);
      $question.focus();
    });
  }

  function handle(view, ev, d) {
    if (ev === 'conversation') {
      state.conversationId = d.id;
      addConversationLink(d.id, d.title);
    } else if (ev === 'token') {
      view.text += d.text;
      paint(view);
    } else if (ev === 'thinking') {
      // text written before the tool calls ("Let me look that up") becomes a small note above the lookups
      if (view.text.trim()) view.notes.appendChild(el('div', 'tc-note', TurfMarkdown.render(view.text)));
      view.text = '';
      paint(view);
    } else if (ev === 'tool_start') {
      var chip = toolChip(d);
      view.chips[d.id] = chip;
      view.tools.appendChild(chip);
      scrollDown();
    } else if (ev === 'tool_end') {
      if (view.chips[d.id]) finishChip(view.chips[d.id], d);
    } else if (ev === 'done') {
      view.text = d.text;
      var u = d.usage || {};
      var prompt = (u.input_tokens || 0) + (u.cache_creation_tokens || 0) + (u.cache_read_tokens || 0);
      view.foot.innerHTML = '<span><i class="bi bi-clock me-1"></i>' + (d.ms / 1000).toFixed(1) + ' s</span>' +
        '<span><i class="bi bi-arrow-left-right me-1"></i>' + prompt.toLocaleString() + ' in · ' + (u.output_tokens || 0).toLocaleString() + ' out' +
        (u.cache_read_tokens ? ' · ' + u.cache_read_tokens.toLocaleString() + ' cached' : '') + '</span>' +
        '<span><i class="bi bi-currency-dollar"></i>' + Number(d.costUsd || 0).toFixed(4) + '</span>';
    } else if (ev === 'error') {
      view.foot.innerHTML = '<div class="alert alert-warning py-1 px-2 small mb-0"><i class="bi bi-exclamation-triangle me-1"></i>' +
        TurfMarkdown.escape(d.message) + '</div>';
    }
  }

  function loadConversation(id) {
    if (state.busy) return;
    fetch('/api/conversations/' + id, { headers: { 'Accept': 'application/json' } }).then(function (r) {
      if (r.status === 401) { window.location = '/login?next=/chat'; return null; }
      if (!r.ok) throw new Error('HTTP ' + r.status);
      return r.json();
    }).then(function (c) {
      if (!c) return;
      state.conversationId = c.id;
      $messages.innerHTML = '';
      $welcome = null;
      c.messages.forEach(function (m) {
        if (m.role === 'USER') { addUser(m.content); return; }
        var view = addAssistant();
        (m.tools || []).forEach(function (t) { var chip = toolChip(t); view.tools.appendChild(chip); finishChip(chip, t); });
        view.body.innerHTML = TurfMarkdown.render(m.content);
        if (m.error) view.foot.innerHTML = '<span class="text-muted small">' + TurfMarkdown.escape(m.error) + '</span>';
      });
      markActive(c.id);
      scrollDown();
    }).catch(function (e) { console.error(e); });
  }

  function newChat() {
    if (state.busy) return;
    window.location = '/chat';
  }

  $form.addEventListener('submit', function (e) {
    e.preventDefault();
    var text = $question.value;
    $question.value = '';
    autosize();
    ask(text);
  });

  $question.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); $form.requestSubmit(); }
  });

  function autosize() { $question.style.height = 'auto'; $question.style.height = Math.min($question.scrollHeight, 200) + 'px'; }
  $question.addEventListener('input', autosize);

  document.addEventListener('click', function (e) {
    var s = e.target.closest('.tc-suggestion');
    if (s) { ask(s.textContent.trim()); return; }
    var a = e.target.closest('.tc-conv');
    if (a) { e.preventDefault(); loadConversation(a.dataset.id); return; }
    var arch = e.target.closest('.tc-archive');
    if (arch) {
      e.preventDefault();
      var id = arch.dataset.id;
      fetch('/api/conversations/' + id + '/archive', { method: 'POST' }).then(function (r) {
        if (!r.ok) return;
        var li = $list.querySelector('li[data-id="' + id + '"]');
        if (li) li.remove();
        if (String(state.conversationId) === String(id)) newChat();
      });
    }
  });
  document.getElementById('newChat').addEventListener('click', newChat);

  $question.focus();
})();
