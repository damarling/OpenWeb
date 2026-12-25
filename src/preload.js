const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('browser', {
  act: (name, arg) => ipcRenderer.send('action', name, arg),
  onState: fn => ipcRenderer.on('state', (_e, s) => fn(s)),
  onFocusAddress: fn => ipcRenderer.on('focus-address', fn)
});
