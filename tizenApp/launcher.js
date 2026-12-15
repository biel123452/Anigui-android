(function (root) {
  'use strict';

  function studioUrl(raw) {
    // A top-level navigation keeps the Studio's same-origin controls and cookies isolated.
    var value = String(raw || '').trim();
    var match = /^(?:http:\/\/)?((?:0|[1-9][0-9]{0,2})(?:\.(?:0|[1-9][0-9]{0,2})){3})(?::8766)?\/?$/.exec(value);
    if (!match) return null;
    var octets = match[1].split('.').map(Number);
    if (octets.some(function (octet) { return octet > 255; })) return null;
    var privateAddress = octets[0] === 10 ||
      (octets[0] === 172 && octets[1] >= 16 && octets[1] <= 31) ||
      (octets[0] === 192 && octets[1] === 168);
    return privateAddress ? 'http://' + match[1] + ':8766/samsung#app' : null;
  }

  if (typeof module !== 'undefined' && module.exports) module.exports = studioUrl;
  if (!root || !root.document) return;
  var document = root.document;
  var address = document.getElementById('address');
  var open = document.getElementById('open');
  var feedback = document.getElementById('feedback');
  try { address.value = root.localStorage.getItem('lumetela.studio') || ''; } catch (_) {}
  (studioUrl(address.value) ? open : address).focus();

  document.getElementById('connect').addEventListener('submit', function (event) {
    event.preventDefault();
    var url = studioUrl(address.value);
    if (!url) {
      feedback.textContent = 'Confira o IP local e use a porta 8766, como no Estúdio.';
      address.focus();
      return;
    }
    feedback.textContent = '';
    try { root.localStorage.setItem('lumetela.studio', address.value.trim()); } catch (_) {}
    root.location.assign(url);
  });

  document.addEventListener('keydown', function (event) {
    var code = event.keyCode;
    if ((code === 38 || code === 37) && document.activeElement === open) {
      event.preventDefault();
      address.focus();
    } else if (code === 40 || (code === 39 && document.activeElement !== address)) {
      event.preventDefault();
      open.focus();
    } else if (code === 10009 && root.tizen) {
      event.preventDefault();
      try { root.tizen.application.getCurrentApplication().exit(); } catch (_) {}
    }
  });
}(typeof window === 'undefined' ? null : window));
