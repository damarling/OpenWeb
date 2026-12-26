package org.openweb.browser;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private final List<WebView> tabs = new ArrayList<>();
    private WebView web;
    private EditText address;
    private FrameLayout pages;
    private Button tabsButton;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setTitle("Open Web");
        if (getActionBar() != null) getActionBar().hide();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });

        LinearLayout bar = new LinearLayout(this);
        address = new EditText(this);
        address.setSingleLine();
        address.setHint("Search or enter address");
        address.setSelectAllOnFocus(true);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            go(address.getText().toString());
            return true;
        });
        bar.addView(address, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("↻", v -> web.reload()));
        tabsButton = button("1", v -> showTabs());
        bar.addView(tabsButton);

        pages = new FrameLayout(this);
        root.addView(bar);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        newTab(getIntent().getDataString());
        if (state == null) checkForUpdates();
    }

    private void checkForUpdates() {
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                        "https://api.github.com/repos/damarling/open-web/releases/latest").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                if (c.getResponseCode() != 200) return;
                String body;
                try (Scanner in = new Scanner(c.getInputStream(), "UTF-8")) {
                    body = in.useDelimiter("\\A").next();
                }
                String latest = new org.json.JSONObject(body).getString("tag_name").replaceFirst("^v", "");
                String mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                if (!isNewer(latest, mine)) return;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    new AlertDialog.Builder(this).setTitle("Open Web " + latest + " is available")
                            .setPositiveButton("Download", (d, i) ->
                                    newTab("https://github.com/damarling/open-web/releases/latest"))
                            .setNegativeButton("Later", null).show();
                });
            } catch (Exception e) {
                // Offline or unexpected reply: try again next launch.
            }
        }).start();
    }

    private static boolean isNewer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length ? Integer.parseInt(x[i]) : 0;
            int n = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (m != n) return m > n;
        }
        return false;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getDataString() != null) newTab(intent.getDataString());
    }

    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setOnClickListener(click);
        return b;
    }

    private void newTab(String url) {
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        w.setWebChromeClient(new WebChromeClient());
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = String.valueOf(r.getUrl().getScheme());
                if (scheme.equals("http") || scheme.equals("https")) return false;
                if ((scheme.equals("mailto") || scheme.equals("tel")) && r.hasGesture()) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); }
                    catch (ActivityNotFoundException e) { toast("No app can open this link"); }
                }
                return true;
            }
            @Override public void doUpdateVisitedHistory(WebView v, String u, boolean reload) {
                if (v == web && !address.hasFocus()) showUrl();
            }
        });
        w.setDownloadListener((link, agent, disposition, mime, length) -> download(link, agent, disposition, mime));
        tabs.add(w);
        pages.addView(w);
        select(w);
        if (url != null) w.loadUrl(url);
        else {
            w.loadData("<meta name=viewport content='width=device-width'><h1 style='font-family:sans-serif;text-align:center;margin-top:30vh'>Open Web</h1>", "text/html", "utf-8");
            address.requestFocus();
        }
    }

    private void select(WebView w) {
        web = w;
        for (WebView t : tabs) t.setVisibility(t == w ? View.VISIBLE : View.GONE);
        tabsButton.setText(String.valueOf(tabs.size()));
        address.clearFocus();
        showUrl();
    }

    private void showUrl() {
        String u = web.getUrl();
        address.setText(u != null && u.startsWith("http") ? u : "");
    }

    private void closeTab() {
        WebView old = web;
        int i = tabs.indexOf(old);
        tabs.remove(old);
        pages.removeView(old);
        old.destroy();
        if (tabs.isEmpty()) newTab(null);
        else select(tabs.get(Math.min(i, tabs.size() - 1)));
    }

    private void showTabs() {
        String[] names = new String[tabs.size()];
        for (int i = 0; i < names.length; i++) {
            String t = tabs.get(i).getTitle();
            names[i] = (tabs.get(i) == web ? "● " : "") + (t == null || t.isEmpty() ? "New tab" : t);
        }
        new AlertDialog.Builder(this).setTitle("Tabs")
                .setItems(names, (d, i) -> select(tabs.get(i)))
                .setPositiveButton("New tab", (d, i) -> newTab(null))
                .setNegativeButton("Close current", (d, i) -> closeTab())
                .show();
    }

    private void go(String input) {
        String t = input.trim();
        if (t.isEmpty()) return;
        String url;
        if (t.matches("(?i)https?://.*")) url = t;
        else if (t.matches("[^\\s/]+\\.[A-Za-z]{2,}(:\\d+)?([/?#]\\S*)?")) url = "https://" + t;
        else url = "https://duckduckgo.com/?q=" + Uri.encode(t);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(address.getWindowToken(), 0);
        address.clearFocus();
        web.requestFocus();
        web.loadUrl(url);
    }

    private void download(String link, String agent, String disposition, String mime) {
        if (!link.startsWith("http")) { toast("This download isn't supported yet"); return; }
        String name = URLUtil.guessFileName(link, disposition, mime);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(link));
        r.addRequestHeader("User-Agent", agent);
        String cookie = CookieManager.getInstance().getCookie(link);
        if (cookie != null) r.addRequestHeader("Cookie", cookie);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
        toast("Downloading " + name);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else if (tabs.size() > 1) closeTab();
        else super.onBackPressed();
    }
}
