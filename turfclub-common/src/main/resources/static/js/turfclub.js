/* Rollingstone Turf Club - shared UI behaviour for every service. */
(function () {
  'use strict';

  /* Confirm before destructive actions: <form data-confirm="Delete this value?"> */
  document.addEventListener('submit', function (event) {
    var form = event.target;
    var message = form.getAttribute && form.getAttribute('data-confirm');
    if (message && !window.confirm(message)) {
      event.preventDefault();
    }
  });

  /* Auto-submit filter selects: <select data-autosubmit> */
  document.addEventListener('change', function (event) {
    var el = event.target;
    if (el.hasAttribute && el.hasAttribute('data-autosubmit') && el.form) {
      el.form.submit();
    }
  });

  /*
   * Typeahead picker:
   *   <div class="tc-lookup">
   *     <input type="text" class="form-control" data-lookup="/lookup/parties?type=PERSON" data-target="partyId">
   *     <input type="hidden" id="partyId" name="partyId">
   *   </div>
   * The endpoint returns [{id, label, type}]. Clearing the text clears the hidden id.
   */
  function initLookup(input) {
    var hidden = document.getElementById(input.getAttribute('data-target'));
    var base = input.getAttribute('data-lookup');
    var menu = document.createElement('div');
    menu.className = 'list-group tc-lookup-menu d-none';
    input.parentNode.appendChild(menu);
    input.setAttribute('autocomplete', 'off');
    var timer = null;
    var activeIndex = -1;

    function close() { menu.classList.add('d-none'); menu.innerHTML = ''; activeIndex = -1; }

    function choose(item) {
      if (hidden) { hidden.value = item.id; hidden.dispatchEvent(new Event('change', { bubbles: true })); }
      input.value = item.label;
      input.classList.remove('is-invalid');
      close();
    }

    function render(items) {
      menu.innerHTML = '';
      if (!items.length) {
        var none = document.createElement('div');
        none.className = 'list-group-item text-muted';
        none.textContent = 'No matches';
        menu.appendChild(none);
      }
      items.forEach(function (item) {
        var a = document.createElement('button');
        a.type = 'button';
        a.className = 'list-group-item list-group-item-action';
        a.textContent = item.label;
        a.addEventListener('mousedown', function (e) { e.preventDefault(); choose(item); });
        menu.appendChild(a);
      });
      menu.classList.remove('d-none');
    }

    function search() {
      var q = input.value.trim();
      if (hidden) { hidden.value = ''; }
      if (q.length < 2) { close(); return; }
      var url = base + (base.indexOf('?') >= 0 ? '&' : '?') + 'q=' + encodeURIComponent(q);
      fetch(url, { headers: { 'Accept': 'application/json' }, credentials: 'same-origin' })
        .then(function (r) { return r.ok ? r.json() : []; })
        .then(render)
        .catch(close);
    }

    input.addEventListener('input', function () {
      clearTimeout(timer);
      timer = setTimeout(search, 250);
    });
    input.addEventListener('keydown', function (e) {
      var items = menu.querySelectorAll('.list-group-item-action');
      if (!items.length) { return; }
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault();
        activeIndex = (activeIndex + (e.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length;
        items.forEach(function (el, i) { el.classList.toggle('active', i === activeIndex); });
      } else if (e.key === 'Enter' && activeIndex >= 0) {
        e.preventDefault();
        items[activeIndex].dispatchEvent(new MouseEvent('mousedown'));
      } else if (e.key === 'Escape') {
        close();
      }
    });
    input.addEventListener('blur', function () { setTimeout(close, 150); });
  }

  /* Exposed so pages can wire pickers on rows they add dynamically (e.g. journal lines). */
  window.TurfClub = { initLookup: initLookup };

  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('input[data-lookup]').forEach(initLookup);
    document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
      if (window.bootstrap) { new window.bootstrap.Tooltip(el); }
    });
  });
})();
