const { app, BrowserWindow, WebContentsView, ipcMain, Menu, session, nativeTheme, dialog, shell, net } = require('electron');
const path = require('path');
const { toURL } = require('./url');

const TOOLBAR = 84; // must match the toolbar height in ui.html
const HOME = path.join(__dirname, 'newtab.html');
let win, tabs = [], active = null, nextId = 1;

const current = () => tabs.find(t => t.id === active);
const wc = () => current()?.view.webContents;

function send() {
  if (!win || win.isDestroyed()) return;
  win.webContents.send('state', {
    active,
    tabs: tabs.map(({ id, view }) => {
      const c = view.webContents, url = c.getURL();
      const home = url.startsWith('file:') && url.endsWith('/newtab.html');
      return { id, title: home ? 'New tab' : c.getTitle() || url, url: home ? '' : url,
        loading: c.isLoading(), back: c.navigationHistory.canGoBack(),
        forward: c.navigationHistory.canGoForward() };
    })
  });
}

function layout() {
  const { width, height } = win.getContentBounds();
  current()?.view.setBounds({ x: 0, y: TOOLBAR, width, height: Math.max(0, height - TOOLBAR) });
}

function select(id) {
  for (const t of tabs) t.view.setVisible(t.id === id);
  active = id;
  layout();
  send();
}

function focusAddress() {
  win.webContents.focus();
  win.webContents.send('focus-address');
}

function newTab(url) {
  const view = new WebContentsView({ webPreferences: { sandbox: true, contextIsolation: true } });
  view.setBackgroundColor('#ffffff');
  const c = view.webContents, id = nextId++;
  tabs.push({ id, view });
  win.contentView.addChildView(view);
  for (const e of ['did-start-loading', 'did-stop-loading', 'page-title-updated', 'did-navigate', 'did-navigate-in-page'])
    c.on(e, send);
  c.on('did-fail-load', (_e, code, desc, failed, isMain) => {
    if (!isMain || code === -3) return; // -3 means the load was cancelled
    const safe = s => s.replace(/[&<>]/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[ch]));
    c.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(
      `<title>Page didn't load</title><body style="font:16px system-ui;padding:48px"><h1>This page didn't load</h1><p>${safe(failed)}</p><p>${safe(desc)}. Check the address and your connection, then try again.</p>`));
  });
  c.setWindowOpenHandler(({ url }) => {
    if (/^https?:/.test(url)) newTab(url);
    return { action: 'deny' };
  });
  url ? c.loadURL(url) : c.loadFile(HOME);
  select(id);
  if (!url) focusAddress();
}

function closeTab(id) {
  const i = tabs.findIndex(t => t.id === id);
  if (i < 0) return;
  const [tab] = tabs.splice(i, 1);
  win.contentView.removeChildView(tab.view);
  tab.view.webContents.close();
  if (!tabs.length) return win.close();
  select(id === active ? tabs[Math.min(i, tabs.length - 1)].id : active);
}

const REPO = 'damarling/open-web';

const isNewer = (a, b) => a.localeCompare(b, undefined, { numeric: true }) > 0;

// manual: also report "up to date" and errors. The startup check stays quiet.
async function checkForUpdates(manual) {
  const tell = options => win && dialog.showMessageBox(win, { title: 'Open Web', ...options });
  try {
    const res = await net.fetch(`https://api.github.com/repos/${REPO}/releases/latest`);
    if (!res.ok && res.status !== 404) throw new Error(`GitHub answered ${res.status}`);
    const latest = res.ok ? (await res.json()).tag_name.replace(/^v/, '') : null;
    if (latest && isNewer(latest, app.getVersion())) {
      const answer = await tell({ message: `Open Web ${latest} is available`,
        detail: `You have ${app.getVersion()}.`, buttons: ['Download', 'Later'], cancelId: 1 });
      if (answer?.response === 0) shell.openExternal(`https://github.com/${REPO}/releases/latest`);
    } else if (manual) tell({ message: 'No newer version found' });
  } catch (err) {
    if (manual) tell({ message: "Couldn't check for updates", detail: err.message });
  }
}

const actions = {
  update: () => checkForUpdates(true),
  new: () => newTab(),
  close: id => closeTab(id ?? active),
  select,
  back: () => wc()?.navigationHistory.goBack(),
  forward: () => wc()?.navigationHistory.goForward(),
  reload: () => wc()?.reload(),
  stop: () => wc()?.stop(),
  go: text => { const url = toURL(text); if (url) { wc()?.loadURL(url); wc()?.focus(); } }
};

// Colors of the minimize, maximize and close buttons, matching the tab strip.
const overlay = () => ({
  color: nativeTheme.shouldUseDarkColors ? '#0d2628' : '#c9dedb',
  symbolColor: nativeTheme.shouldUseDarkColors ? '#e4f3f0' : '#10302f',
  height: 37
});

function createWindow() {
  tabs = [];
  win = new BrowserWindow({ width: 1200, height: 800, minWidth: 480, title: 'Open Web',
    titleBarStyle: 'hidden', titleBarOverlay: overlay(),
    webPreferences: { preload: path.join(__dirname, 'preload.js') } });
  win.setMenuBarVisibility(false); // shortcuts keep working
  win.loadFile(path.join(__dirname, 'ui.html'));
  win.webContents.once('did-finish-load', () => newTab());
  win.on('resize', layout);
  win.on('closed', () => { for (const t of tabs) t.view.webContents.close(); tabs = []; win = null; });
}

ipcMain.on('action', (e, name, arg) => {
  if (win && e.sender === win.webContents && Object.hasOwn(actions, name)) actions[name](arg);
});

app.whenReady().then(() => {
  // Websites get no camera, mic, location or notification access.
  session.defaultSession.setPermissionRequestHandler((_c, _p, done) => done(false));
  session.defaultSession.setPermissionCheckHandler(() => false);
  const item = (label, accelerator, click) => ({ label, accelerator, click });
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    ...(process.platform === 'darwin' ? [{ role: 'appMenu' }] : []),
    { label: 'Browse', submenu: [
      item('New tab', 'CmdOrCtrl+T', () => newTab()),
      item('Close tab', 'CmdOrCtrl+W', () => closeTab(active)),
      item('Focus address bar', 'CmdOrCtrl+L', focusAddress),
      item('Reload', 'CmdOrCtrl+R', actions.reload),
      item('Back', 'Alt+Left', actions.back),
      item('Forward', 'Alt+Right', actions.forward)
    ] },
    { role: 'editMenu' }
  ]));
  createWindow();
  setTimeout(() => checkForUpdates(false), 3000);
  nativeTheme.on('updated', () => {
    if (win && process.platform !== 'darwin') win.setTitleBarOverlay(overlay());
  });
  app.on('activate', () => { if (!win) createWindow(); });
});
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
