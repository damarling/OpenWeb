package org.openweb.browser;

import android.os.Bundle;
import android.webkit.*;

// Runs in its own process with its own WebView data, which is wiped on close.
public class PrivateActivity extends MainActivity {
    private static boolean ready;

    @Override protected boolean isPrivate() { return true; }

    @Override protected void onCreate(Bundle state) {
        if (!ready) {
            WebView.setDataDirectorySuffix("private");
            ready = true;
            wipe();
        }
        super.onCreate(state);
    }

    @Override protected void onDestroy() {
        if (isFinishing()) wipe();
        super.onDestroy();
    }

    private void wipe() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        WebView w = new WebView(this);
        w.clearCache(true);
        w.destroy();
    }
}
