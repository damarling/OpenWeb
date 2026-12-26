const $ = id => document.getElementById(id);
const address = $('address'), strip = $('strip');
let tab, lastActive;

function button(text, label, onclick) {
  const b = document.createElement('button');
  b.textContent = text; b.title = label; b.onclick = onclick;
  return b;
}

browser.onState(({ tabs, active }) => {
  tab = tabs.find(t => t.id === active);
  strip.replaceChildren(...tabs.map(t => {
    const el = document.createElement('div');
    el.className = 'tab' + (t.id === active ? ' on' : '');
    const close = button('×', 'Close tab', () => browser.act('close', t.id));
    el.append(button(t.title, t.title, () => browser.act('select', t.id)), close);
    return el;
  }), button('+', 'New tab', () => browser.act('new')));
  if (!tab) return;
  if (active !== lastActive || document.activeElement !== address) address.value = tab.url;
  lastActive = active;
  $('back').disabled = !tab.back;
  $('forward').disabled = !tab.forward;
  $('reload').textContent = tab.loading ? '✕' : '↻';
  $('reload').title = tab.loading ? 'Stop' : 'Reload';
});

$('back').onclick = () => browser.act('back');
$('forward').onclick = () => browser.act('forward');
$('reload').onclick = () => browser.act(tab?.loading ? 'stop' : 'reload');
address.onkeydown = e => { if (e.key === 'Enter') browser.act('go', address.value); };
address.onfocus = () => address.select();
browser.onFocusAddress(() => { address.focus(); address.select(); });
$('update').onclick = () => browser.act('update');
