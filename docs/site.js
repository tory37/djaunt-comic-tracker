// Find a comic: hides the weeks and books that don't mention it.
(function () {
  var q = document.getElementById('q');
  if (!q) return;
  var cards = Array.prototype.slice.call(document.querySelectorAll('.card'));
  var text = cards.map(function (c) { return c.textContent.toLowerCase(); });
  var secs = Array.prototype.slice.call(document.querySelectorAll('.sec'));
  var subs = Array.prototype.slice.call(document.querySelectorAll('.sub, .sec-body > .note, .sub + .note'));
  var n = document.getElementById('qn');
  var timer;
  function run() {
    var v = q.value.trim().toLowerCase();
    var shown = 0;
    cards.forEach(function (c, i) {
      var hit = !v || text[i].indexOf(v) >= 0;
      c.classList.toggle('hidden', !hit);
      if (hit) shown++;
    });
    subs.forEach(function (s) { s.classList.toggle('hidden', !!v); });
    secs.forEach(function (s) {
      var any = s.querySelector('.card:not(.hidden)');
      s.classList.toggle('hidden', !any);
      if (v && any) s.querySelector('details').open = true;
    });
    n.textContent = v ? shown + (shown === 1 ? ' match' : ' matches') : '';
  }
  q.addEventListener('input', function () { clearTimeout(timer); timer = setTimeout(run, 120); });
})();
