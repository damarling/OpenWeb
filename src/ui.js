const $ = id => document.getElementById(id);
const address = $('address'), strip = $('strip');
let tab, lastActive, asking = false, placeholder = '';

// The address bar doubles as the input for a custom search engine.
function endAsking() {
  if (!asking) return;
  asking = false;
  address.placeholder = placeholder;
  address.value = tab?.url ?? '';
}

function button(text, label, onclick) {
  const b = document.createElement('button');
  b.textContent = text; b.title = label; b.onclick = onclick;
  return b;
}

browser.onState(({ tabs, active, isPrivate }) => {
  document.body.classList.toggle('private', isPrivate);
  address.placeholder = isPrivate ? 'Private: search or enter an address' : 'Search or enter an address';
  tab = tabs.find(t => t.id === active);
  strip.replaceChildren(...tabs.map(t => {
    const el = document.createElement('div');
    el.className = 'tab' + (t.id === active ? ' on' : '');
    const close = button('×', 'Close tab', () => browser.act('close', t.id));
    el.append(button(t.title, t.title, () => browser.act('select', t.id)), close);
    return el;
  }), button('+', 'New tab', () => browser.act('new')));
  if (!tab) return;
  if (!asking && (active !== lastActive || document.activeElement !== address)) address.value = tab.url;
  lastActive = active;
  $('star').textContent = tab.marked ? '★' : '☆';
  $('back').disabled = !tab.back;
  $('forward').disabled = !tab.forward;
  $('reload').textContent = tab.loading ? '✕' : '↻';
  $('reload').title = tab.loading ? 'Stop' : 'Reload';
});

$('back').onclick = () => browser.act('back');
$('forward').onclick = () => browser.act('forward');
$('reload').onclick = () => browser.act(tab?.loading ? 'stop' : 'reload');
address.onkeydown = e => {
  if (e.key === 'Escape') { endAsking(); address.blur(); }
  if (e.key !== 'Enter') return;
  if (!asking) return browser.act('go', address.value);
  browser.act('setEngine', address.value);
  endAsking();
};
address.onblur = endAsking;
browser.onAskEngine(current => {
  if (!asking) placeholder = address.placeholder;
  asking = true;
  address.placeholder = 'Search URL with %s for the words, then Enter';
  address.value = current;
  address.focus();
});
address.onfocus = () => address.select();
browser.onFocusAddress(() => { address.focus(); address.select(); });
$('star').onclick = () => browser.act('toggleBookmark');
$('menu').onclick = () => browser.act('showMenu');
