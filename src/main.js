const { app, BrowserWindow, WebContentsView, ipcMain, Menu, session, nativeTheme, dialog, shell } = require('electron');
const path = require('path');
const fs = require('fs');
const { pathToFileURL } = require('url');
const { toURL, ENGINES } = require('./url');

const TOOLBAR = 84; // must match the toolbar height in ui.html
app.setPath('userData', path.join(app.getPath('appData'), 'Open Web'));
const HOME = path.join(__dirname, 'newtab.html');
const windows = new Map(); // UI webContents id -> window controller
let privateCount = 0;
const focused = () => windows.get(BrowserWindow.getFocusedWindow()?.webContents.id);

const bookmarkFile = () => path.join(app.getPath('userData'), 'bookmarks.json');
let bookmarks = [];
function saveBookmarks() {
  fs.writeFileSync(bookmarkFile(), JSON.stringify(bookmarks, null, 2));
  for (const w of windows.values()) w.send();
}

const settingsFile = () => path.join(app.getPath('userData'), 'settings.json');
let search = ENGINES.Google, theme = 'system', background = '', side = false, shortcuts = [], image = '';
let history = [], downloads = [];
const GROUPS = ['Red', 'Blue', 'Green', 'Yellow', 'Purple'];
const downloadFile = () => path.join(app.getPath('userData'), 'downloads.json');
const saveDownloads = () => fs.writeFileSync(downloadFile(), JSON.stringify(downloads));
const historyFile = () => path.join(app.getPath('userData'), 'history.json');
const saveHistory = () => fs.writeFileSync(historyFile(), JSON.stringify(history));
const saveSettings = () => fs.writeFileSync(settingsFile(), JSON.stringify({ search, theme, background, side, shortcuts, image }));
function setSearch(template) {
  search = template;
  saveSettings();
}

// Websites get no camera, mic, location or notification access.
function lockDown(ses) {
  ses.setPermissionRequestHandler((_c, _p, done) => done(false));
  ses.setPermissionCheckHandler(() => false);
}

// Downloads and installs new releases (Windows installer and Linux AppImage).
// manual: also report "up to date" and errors. The startup check stays quiet.
let updating = false;
async function checkForUpdates(manual) {
  const tell = options => dialog.showMessageBox({ title: 'OpenWeb', ...options });
  if (updating) return manual && tell({ message: 'An update is already in progress' });
  if (!app.isPackaged) return manual && tell({ message: 'Updates only work in the installed app' });
  updating = true;
  try {
    const { autoUpdater } = require('electron-updater');
    autoUpdater.autoDownload = false;
    const result = await autoUpdater.checkForUpdates();
    if (!result?.isUpdateAvailable) {
      if (manual) await tell({ message: 'You have the latest version' });
      return;
    }
    const { response } = await tell({ message: `OpenWeb ${result.updateInfo.version} is available`,
      detail: 'OpenWeb will download it, then restart to finish.', buttons: ['Update now', 'Later'], cancelId: 1 });
    if (response !== 0) return;
    const bar = value => { for (const w of windows.values()) w.win.setProgressBar(value); };
    autoUpdater.on('download-progress', p => bar(p.percent / 100));
    try { await autoUpdater.downloadUpdate(); } finally { bar(-1); autoUpdater.removeAllListeners('download-progress'); }
    autoUpdater.quitAndInstall(true, true);
  } catch (err) {
    if (manual) await tell({ message: "Couldn't update", detail: err.message });
  } finally {
    updating = false;
  }
}

// Minimize, maximize and close button colors, matching the tab strip.
function overlay(isPrivate) {
  const dark = isPrivate || nativeTheme.shouldUseDarkColors;
  return { color: isPrivate ? '#2b1b47' : dark ? '#000000' : '#e4e4e4',
    symbolColor: dark ? '#f2f2f2' : '#111111', height: 37 };
}

const linkIn = argv => argv.find(a => /^https?:\/\//i.test(a));

async function makeDefault() {
  if (process.platform === 'win32') {
    // Windows only lets the user choose, so open the right Settings page.
    return shell.openExternal('ms-settings:defaultapps?registeredAppUser=OpenWeb');
  }
  const ok = ['http', 'https'].map(p => app.setAsDefaultProtocolClient(p)).every(Boolean);
  dialog.showMessageBox({ title: 'OpenWeb', message: ok ? 'OpenWeb is now your default browser'
    : "Couldn't set it here. Choose OpenWeb in your system's default apps settings." });
}

function createWindow(isPrivate = false, startUrl) {
  // A partition without "persist:" lives in memory only.
  const partition = isPrivate ? `private-${++privateCount}` : undefined;
  const ses = partition ? session.fromPartition(partition) : session.defaultSession;
  if (isPrivate) lockDown(ses);
  const tabs = [];
  let active = null, nextId = 1, settingsOpen = false;
  const win = new BrowserWindow({ width: 1200, height: 800, minWidth: 480,
    title: isPrivate ? 'OpenWeb (private)' : 'OpenWeb',
    titleBarStyle: 'hidden', titleBarOverlay: overlay(isPrivate),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), partition } });
  const uiId = win.webContents.id;
  const wc = () => tabs.find(t => t.id === active)?.view.webContents;
  const isHome = url => url.startsWith('file:') && url.split('?')[0].endsWith('/newtab.html');

  function send() {
    if (win.isDestroyed()) return;
    win.webContents.send('state', {
      active, isPrivate, side, settingsOpen, settings: { search, theme, background }, engines: ENGINES,
      tabs: tabs.map(({ id, view, group }) => {
        const c = view.webContents, url = c.getURL(), home = isHome(url);
        return { id, group, title: home ? 'New tab' : c.getTitle() || url, url: home ? '' : url,
          marked: bookmarks.some(b => b.url === url),
          loading: c.isLoading(), back: c.navigationHistory.canGoBack(),
          forward: c.navigationHistory.canGoForward() };
      })
    });
  }

  function layout() {
    const { width, height } = win.getContentBounds();
    const x = side ? 200 : 0, y = side ? 46 : TOOLBAR; // match ui.html
    const view = tabs.find(t => t.id === active)?.view;
    view?.setBounds({ x, y, width: Math.max(0, width - x), height: Math.max(0, height - y) });
    view?.setVisible(!settingsOpen);
  }

  function select(id) {
    for (const t of tabs) t.view.setVisible(t.id === id);
    active = id;
    settingsOpen = false;
    layout();
    send();
  }

  function focusAddress() {
    win.webContents.focus();
    win.webContents.send('focus-address');
  }

  function newTab(url) {
    const view = new WebContentsView({ webPreferences: { sandbox: true, contextIsolation: true, partition } });
    view.setBackgroundColor('#ffffff');
    const c = view.webContents, id = nextId++;
    tabs.push({ id, view });
    win.contentView.addChildView(view);
    for (const e of ['did-start-loading', 'did-stop-loading', 'page-title-updated', 'did-navigate', 'did-navigate-in-page'])
      c.on(e, send);
    c.on('did-fail-load', (_e, code, desc, failed, isMain) => {
      if (!isMain || code === -3) return; // -3 means the load was cancelled
      const safe = t => t.replace(/[&<>]/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[ch]));
      c.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(
        `<title>Page didn't load</title><body style="font:16px system-ui;padding:48px"><h1>This page didn't load</h1><p>${safe(failed)}</p><p>${safe(desc)}. Check the address and your connection, then try again.</p>`));
    });
    c.setWindowOpenHandler(({ url }) => {
      if (/^https?:/.test(url)) newTab(url);
      return { action: 'deny' };
    });
    if (!isPrivate) c.on('did-navigate', (_e, visited) => {
      if (!/^https?:/.test(visited)) return;
      history = [{ url: visited }, ...history.filter(h => h.url !== visited)].slice(0, 500);
      saveHistory();
    });
    const loadHome = () => c.loadFile(HOME, { query: {
      bg: background === 'image' ? '' : background,
      img: background === 'image' ? image : '',
      shortcuts: JSON.stringify(shortcuts)
    } });
    c.on('will-navigate', (e, target) => {
      if (!target.startsWith('openweb:')) return;
      e.preventDefault();
      if (!isHome(c.getURL())) return; // websites can't use these
      const { hostname: action, searchParams: q } = new URL(target);
      if (action === 'go') {
        const next = toURL(q.get('q'), search);
        if (next) c.loadURL(next);
        return;
      }
      if (action === 'add') {
        const next = toURL(q.get('url'), search);
        if (next && /^https?:/.test(next)) shortcuts.push({ name: q.get('name').trim() || new URL(next).hostname, url: next });
      }
      if (action === 'remove') shortcuts.splice(Number(q.get('i')), 1);
      saveSettings();
      loadHome();
    });
    url ? c.loadURL(url) : loadHome();
    select(id);
    if (!url) focusAddress();
  }

  function closeTab(id = active) {
    const i = tabs.findIndex(t => t.id === id);
    if (i < 0) return;
    const [tab] = tabs.splice(i, 1);
    win.contentView.removeChildView(tab.view);
    tab.view.webContents.close();
    if (!tabs.length) return win.close();
    select(id === active ? tabs[Math.min(i, tabs.length - 1)].id : active);
  }

  function toggleBookmark() {
    const c = wc(), url = c?.getURL();
    if (!url || !/^https?:/.test(url)) return;
    const i = bookmarks.findIndex(b => b.url === url);
    if (i < 0) bookmarks.push({ url, title: c.getTitle() || url });
    else bookmarks.splice(i, 1);
    saveBookmarks();
  }

  // A native menu, so it draws above the web page.
  function showBookmarks() {
    const items = bookmarks.map(b => ({ label: b.title.slice(0, 60).replace(/&/g, '&&'), click: () => wc()?.loadURL(b.url) }));
    Menu.buildFromTemplate(items.length ? items : [{ label: 'No bookmarks yet', enabled: false }]).popup({ window: win });
  }

  function showMenu() {
    const open = url => wc()?.loadURL(url);
    const short = t => t.slice(0, 60).replace(/&/g, '&&');
    Menu.buildFromTemplate([
      { label: 'New tab', click: () => newTab() },
      { label: 'New private window', click: () => createWindow(true) },
      { type: 'separator' },
      { label: 'Bookmarks', click: showBookmarks },
      { label: 'History', submenu: [
      { label: 'Downloads', submenu: downloads.length
        ? downloads.slice(0, 25).map(d => ({ label: short(d.name), click: () => shell.showItemInFolder(d.path) }))
        : [{ label: 'No downloads yet', enabled: false }] },
        { type: 'separator' },
        ...(history.length
          ? history.slice(0, 25).map(h => ({ label: short(h.url), click: () => open(h.url) }))
          : [{ label: 'No history yet', enabled: false }])
      ] },
      { label: 'Settings', click: () => showSettings(true) }
    ]).popup({ window: win });
  }

  function showSettings(open) {
    settingsOpen = open;
    if (open) win.webContents.focus();
    layout();
    send();
  }

  const refreshAll = () => { saveSettings(); for (const w of windows.values()) w.refresh(); };
  const change = ({ key, value }) => {
    if (key === 'theme') theme = nativeTheme.themeSource = value;
    if (key === 'background') background = value;
    if (key === 'side') side = value;
    refreshAll();
  };

  const actions = {
    showMenu, change, makeDefault,
    openUrl: url => newTab(url),
    groupMenu: id => {
      const tab = tabs.find(t => t.id === id);
      if (!tab) return;
      const assign = group => {
        tab.group = group;
        // keep tabs of one group next to each other (no group first)
        tabs.sort((a, b) => GROUPS.indexOf(a.group) - GROUPS.indexOf(b.group));
        send();
      };
      Menu.buildFromTemplate([
        ...GROUPS.map(g => ({ label: `Add to ${g} group`, type: 'radio', checked: tab.group === g, click: () => assign(g) })),
        { label: 'Remove from group', enabled: !!tab.group, click: () => assign(undefined) }
      ]).popup({ window: win });
    },
    pickImage: async () => {
      const { filePaths: [file] } = await dialog.showOpenDialog(win, { properties: ['openFile'],
        filters: [{ name: 'Images', extensions: ['png', 'jpg', 'jpeg', 'webp', 'gif'] }] });
      if (!file) return send();
      const copy = path.join(app.getPath('userData'), 'background' + path.extname(file).toLowerCase());
      fs.copyFileSync(file, copy);
      image = pathToFileURL(copy).href + '?t=' + Date.now();
      background = 'image';
      refreshAll();
    },
    openSettings: () => showSettings(true),
    closeSettings: () => showSettings(false),
    clearHistory: () => { history = []; saveHistory(); downloads = []; saveDownloads(); },
    clearBookmarks: () => { bookmarks = []; saveBookmarks(); },
    setEngine: text => {
      const template = String(text).trim();
      if (/^https?:\/\/\S+$/.test(template) && template.includes('%s')) setSearch(template);
      else return dialog.showMessageBox(win, { message: 'Search engine not changed',
        detail: 'The address must start with https:// and contain %s where the search words go.' });
      send();
    },
    new: () => newTab(), close: closeTab, select, focusAddress, toggleBookmark, showBookmarks,
    private: () => createWindow(true),
    update: () => checkForUpdates(true),
    back: () => wc()?.navigationHistory.goBack(),
    forward: () => wc()?.navigationHistory.goForward(),
    reload: () => wc()?.reload(),
    stop: () => wc()?.stop(),
    go: text => { const url = toURL(text, search); if (url) { wc()?.loadURL(url); wc()?.focus(); } }
  };

  windows.set(uiId, { win, isPrivate, actions, send, refresh: () => { layout(); send(); } });
  win.setMenuBarVisibility(false); // shortcuts keep working
  win.loadFile(path.join(__dirname, 'ui.html'));
  win.webContents.once('did-finish-load', () => newTab(startUrl));
  win.on('resize', layout);
  win.on('closed', () => {
    windows.delete(uiId);
    for (const t of tabs) t.view.webContents.close();
    if (isPrivate) { ses.clearStorageData(); ses.clearCache(); }
  });
}

ipcMain.on('action', (e, name, arg) => {
  const w = windows.get(e.sender.id);
  if (w && Object.hasOwn(w.actions, name)) w.actions[name](arg);
});

// A link opened from another app goes to the OpenWeb that is already running.
if (!app.requestSingleInstanceLock()) app.exit();
app.on('second-instance', (_e, argv) => {
  const url = linkIn(argv);
  const target = [...windows.values()].find(w => !w.isPrivate);
  if (!target) return app.isReady() && createWindow(false, url);
  if (url) target.actions.openUrl(url);
  if (target.win.isMinimized()) target.win.restore();
  target.win.focus();
});

app.whenReady().then(() => {
  try { bookmarks = JSON.parse(fs.readFileSync(bookmarkFile(), 'utf8')); } catch { /* none saved yet */ }
  try { ({ search = search, theme = theme, background = background, side = side, shortcuts = shortcuts, image = image } = JSON.parse(fs.readFileSync(settingsFile(), 'utf8'))); } catch { /* default */ }
  try { history = JSON.parse(fs.readFileSync(historyFile(), 'utf8')); } catch { /* none yet */ }
  nativeTheme.themeSource = theme;
  try { downloads = JSON.parse(fs.readFileSync(downloadFile(), 'utf8')); } catch { /* none yet */ }
  // Private windows use their own sessions, so their downloads are not listed.
  session.defaultSession.on('will-download', (_e, item) => item.once('done', (_done, state) => {
    if (state !== 'completed') return;
    downloads = [{ name: item.getFilename(), path: item.getSavePath() }, ...downloads].slice(0, 100);
    saveDownloads();
  }));
  lockDown(session.defaultSession);
  const item = (label, accelerator, name) => ({ label, accelerator, click: () => focused()?.actions[name]() });
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    ...(process.platform === 'darwin' ? [{ role: 'appMenu' }] : []),
    { label: 'Browse', submenu: [
      item('New tab', 'CmdOrCtrl+T', 'new'),
      { label: 'New window', accelerator: 'CmdOrCtrl+N', click: () => createWindow() },
      { label: 'New private window', accelerator: 'CmdOrCtrl+Shift+N', click: () => createWindow(true) },
      item('Close tab', 'CmdOrCtrl+W', 'close'),
      item('Focus address bar', 'CmdOrCtrl+L', 'focusAddress'),
      item('Bookmark page', 'CmdOrCtrl+D', 'toggleBookmark'),
      item('Show bookmarks', 'CmdOrCtrl+Shift+B', 'showBookmarks'),
      item('Reload', 'CmdOrCtrl+R', 'reload'),
      item('Back', 'Alt+Left', 'back'),
      item('Forward', 'Alt+Right', 'forward')
    ] },
    { role: 'editMenu' }
  ]));
  createWindow(false, linkIn(process.argv));
  setTimeout(() => checkForUpdates(false), 3000);
  nativeTheme.on('updated', () => {
    if (process.platform !== 'darwin')
      for (const w of windows.values()) w.win.setTitleBarOverlay(overlay(w.isPrivate));
  });
  app.on('activate', () => { if (!windows.size) createWindow(); });
});
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
