const $ = id => document.getElementById(id);
const address = $('address'), strip = $('strip');
let tab, lastActive;

function button(text, label, onclick) {
  const b = document.createElement('button');
  b.textContent = text; b.title = label; b.onclick = onclick;
  return b;
}

browser.onState(({ tabs, active, isPrivate, side, settingsOpen, settings, engines }) => {
  document.body.classList.toggle('side', side);
  $('settings').hidden = !settingsOpen;
  $('engine').replaceChildren(...Object.entries(engines).map(([name, url]) => new Option(name, url)), new Option('Custom', 'custom'));
  const custom = !Object.values(engines).includes(settings.search);
  $('engine').value = custom ? 'custom' : settings.search;
  if (document.activeElement !== $('custom')) $('custom').value = custom ? settings.search : '';
  $('theme').value = settings.theme;
  $('background').value = settings.background;
  $('side').value = side ? '1' : '';
  document.body.classList.toggle('private', isPrivate);
  address.placeholder = isPrivate ? 'Private: search or enter an address' : 'Search or enter an address';
  tab = tabs.find(t => t.id === active);
  strip.replaceChildren(...tabs.map((t, i) => {
    const el = document.createElement('div');
    el.className = 'tab' + (t.id === active ? ' on' : '');
    const close = button('×', 'Close tab', () => browser.act('close', t.id));
    el.append(button(t.title, t.title, () => browser.act('select', t.id)), close);
    el.oncontextmenu = () => browser.act('groupMenu', t.id);
    if (!t.group) return el;
    el.classList.add('g-' + t.group);
    if (tabs[i - 1]?.group === t.group) return el;
    const chip = document.createElement('span');
    chip.className = 'chip g-' + t.group;
    chip.textContent = t.group;
    const wrap = document.createDocumentFragment();
    wrap.append(chip, el);
    return wrap;
  }), button('+', 'New tab', () => browser.act('new')));
  if (!tab) return;
  if (active !== lastActive || document.activeElement !== address) address.value = tab.url;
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
address.onkeydown = e => { if (e.key === 'Enter') browser.act('go', address.value); };
address.onfocus = () => address.select();
browser.onFocusAddress(() => { address.focus(); address.select(); });
$('star').onclick = () => browser.act('toggleBookmark');
$('menu').onclick = () => browser.act('showMenu');
$('engine').onchange = e => e.target.value === 'custom' ? $('custom').focus() : browser.act('setEngine', e.target.value);
$('custom').onkeydown = e => { if (e.key === 'Enter') browser.act('setEngine', e.target.value); };
for (const key of ['theme', 'background']) $(key).onchange = e => browser.act('change', { key, value: e.target.value });
$('side').onchange = e => browser.act('change', { key: 'side', value: !!e.target.value });
for (const b of document.querySelectorAll('[data-act]')) b.onclick = () => browser.act(b.dataset.act);
