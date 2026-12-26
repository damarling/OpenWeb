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
    private static final String[][] ENGINES = {
        {"Google", "https://www.google.com/search?q=%s"},
        {"DuckDuckGo", "https://duckduckgo.com/?q=%s"},
        {"Bing", "https://www.bing.com/search?q=%s"},
        {"Brave", "https://search.brave.com/search?q=%s"},
        {"Perplexity", "https://www.perplexity.ai/search?q=%s"}
    };
    private final List<WebView> tabs = new ArrayList<>();
    private WebView web;
    private EditText address;
    private FrameLayout pages;
    private Button tabsButton;

    @Override protected void onCreate(Bundle state) {
        String theme = read("theme.txt", "system");
        setTheme(theme.equals("light") ? android.R.style.Theme_DeviceDefault_Light_NoActionBar
                : theme.equals("dark") ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(state);
        getWindow().setTitle("openweb");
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
        bar.addView(button("⋮", this::showMenu));
        if (isPrivate()) {
            root.setBackgroundColor(0xff2b1b47);
            address.setHint("Private browsing");
            address.setTextColor(0xffffffff);
            address.setHintTextColor(0xffc3a6ff);
            for (int i = 1; i < bar.getChildCount(); i++) ((Button) bar.getChildAt(i)).setTextColor(0xffffffff);
        }

        pages = new FrameLayout(this);
        root.addView(bar);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        newTab(getIntent().getDataString());
        if (state == null && !isPrivate()) checkForUpdates();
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
                    new AlertDialog.Builder(this).setTitle("openweb " + latest + " is available")
                            .setPositiveButton("Download", (d, i) ->
                                    install(latest))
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
                if (!isPrivate() && u.startsWith("http")) remember(u);
            }
        });
        w.setDownloadListener((link, agent, disposition, mime, length) -> download(link, agent, disposition, mime));
        if (isPrivate()) {
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        tabs.add(w);
        pages.addView(w);
        select(w);
        if (url != null) w.loadUrl(url);
        else {
            boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;
            String theme = read("theme.txt", "system");
            if (!theme.equals("system")) dark = theme.equals("dark");
            String bg = read("background.txt", "");
            if (bg.isEmpty()) bg = dark ? "#000000" : "#ffffff";
            else dark = false;
            w.loadDataWithBaseURL("file:///android_res/drawable/", "<title>New tab</title><meta name=viewport content='width=device-width'>"
                    + "<body style='background:" + bg + ";color:" + (dark ? "#fff" : "#000") + ";font-family:sans-serif;text-align:center;padding-top:20vh'>"
                    + "<img width=140 src='icon.png' style='border-radius:24px'><h1>openweb</h1>", "text/html", "utf-8", null);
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


    protected boolean isPrivate() { return false; }

    // Read from disk each time: the private window runs in another process.
    private org.json.JSONArray bookmarks() {
        try (Scanner in = new Scanner(openFileInput("bookmarks.json"), "UTF-8")) {
            return new org.json.JSONArray(in.useDelimiter("\\A").next());
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        org.json.JSONArray list = bookmarks();
        String url = web.getUrl();
        int found = -1;
        for (int i = 0; i < list.length(); i++)
            if (list.optJSONObject(i).optString("url").equals(url)) found = i;
        final int index = found;
        if (url != null && url.startsWith("http"))
            menu.getMenu().add(0, 1, 0, index < 0 ? "Bookmark this page" : "Remove bookmark");
        menu.getMenu().add(0, 2, 0, "Bookmarks");
        menu.getMenu().add(0, 5, 0, "History");
        menu.getMenu().add(0, 4, 0, "Settings");
        menu.getMenu().add(0, 3, 0, isPrivate() ? "Close private browsing" : "New private window");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) toggleBookmark(list, index, url);
            else if (item.getItemId() == 2) showBookmarks();
            else if (item.getItemId() == 4) showSettings();
            else if (item.getItemId() == 5) showHistory();
            else if (isPrivate()) finish();
            else startActivity(new Intent(this, PrivateActivity.class));
            return true;
        });
        menu.show();
    }

    private void toggleBookmark(org.json.JSONArray list, int index, String url) {
        try {
            if (index >= 0) list.remove(index);
            else list.put(new org.json.JSONObject().put("url", url).put("title", web.getTitle()));
            try (java.io.OutputStream out = openFileOutput("bookmarks.json", MODE_PRIVATE)) {
                out.write(list.toString().getBytes("UTF-8"));
            }
            toast(index < 0 ? "Bookmarked" : "Bookmark removed");
        } catch (Exception e) {
            toast("Couldn't save the bookmark");
        }
    }

    private void showBookmarks() {
        org.json.JSONArray list = bookmarks();
        String[] names = new String[list.length()];
        for (int i = 0; i < names.length; i++) names[i] = list.optJSONObject(i).optString("title");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Bookmarks");
        if (names.length == 0) dialog.setMessage("No bookmarks yet");
        else dialog.setItems(names, (d, i) -> web.loadUrl(list.optJSONObject(i).optString("url")));
        dialog.show();
    }

    private void closeTab(WebView old) {
        int i = tabs.indexOf(old);
        tabs.remove(old);
        pages.removeView(old);
        old.destroy();
        if (tabs.isEmpty() && isPrivate()) finish();
        else if (tabs.isEmpty()) newTab(null);
        else select(old == web ? tabs.get(Math.min(i, tabs.size() - 1)) : web);
    }

    private void showTabs() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isPrivate() ? "Private tabs" : "Tabs")
                .setView(scroll)
                .setPositiveButton("New tab", (d, i) -> newTab(null))
                .setNegativeButton("Done", null)
                .create();
        fillTabs(list, dialog);
        dialog.show();
    }

    private void fillTabs(LinearLayout list, AlertDialog dialog) {
        list.removeAllViews();
        for (WebView t : tabs) {
            String url = t.getUrl(), title = t.getTitle();
            boolean blank = url == null || !url.startsWith("http");
            String name = blank || title == null || title.isEmpty() ? "New tab" : title;
            LinearLayout row = new LinearLayout(this);
            TextView label = new TextView(this);
            label.setText((t == web ? "● " : "") + name + (blank ? "" : "\n" + Uri.parse(url).getHost()));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextSize(16);
            label.setPadding(48, 28, 16, 28);
            label.setOnClickListener(v -> { select(t); dialog.dismiss(); });
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(button("✕", v -> {
                closeTab(t);
                if (isFinishing()) dialog.dismiss();
                else fillTabs(list, dialog);
            }));
            list.addView(row);
        }
    }

    // Read from disk each time so the private window sees changes too.
    private String searchTemplate() {
        try (Scanner in = new Scanner(openFileInput("search.txt"), "UTF-8")) {
            return in.nextLine();
        } catch (Exception e) {
            return ENGINES[0][1];
        }
    }

    private void saveSearch(String template) {
        try (java.io.OutputStream out = openFileOutput("search.txt", MODE_PRIVATE)) {
            out.write(template.getBytes("UTF-8"));
        } catch (java.io.IOException e) {
            toast("Couldn't save the search engine");
        }
    }

    private void showEngines() {
        String current = searchTemplate();
        String[] names = new String[ENGINES.length + 1];
        int checked = ENGINES.length;
        for (int i = 0; i < ENGINES.length; i++) {
            names[i] = ENGINES[i][0];
            if (ENGINES[i][1].equals(current)) checked = i;
        }
        names[ENGINES.length] = "Custom…";
        new AlertDialog.Builder(this).setTitle("Search engine")
                .setSingleChoiceItems(names, checked, (d, i) -> {
                    d.dismiss();
                    if (i < ENGINES.length) saveSearch(ENGINES[i][1]);
                    else askEngine();
                }).show();
    }

    private void askEngine() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("https://example.com/search?q=%s");
        new AlertDialog.Builder(this).setTitle("Custom search engine")
                .setMessage("Put %s where the search words go.")
                .setView(input)
                .setPositiveButton("Save", (d, i) -> {
                    String t = input.getText().toString().trim();
                    if (t.matches("https?://\\S+") && t.contains("%s")) saveSearch(t);
                    else toast("Use an https:// address containing %s");
                })
                .setNegativeButton("Cancel", null).show();
    }

    private String read(String file, String fallback) {
        try (Scanner in = new Scanner(openFileInput(file), "UTF-8")) {
            return in.useDelimiter("\\A").next();
        } catch (Exception e) {
            return fallback;
        }
    }

    private void write(String file, String text) {
        try (java.io.OutputStream out = openFileOutput(file, MODE_PRIVATE)) {
            out.write(text.getBytes("UTF-8"));
        } catch (java.io.IOException e) {
            toast("Couldn't save");
        }
    }

    private List<String> history() {
        List<String> list = new ArrayList<>();
        for (String line : read("history.txt", "").split("\n")) if (!line.isEmpty()) list.add(line);
        return list;
    }

    private void remember(String url) {
        List<String> list = history();
        list.remove(url);
        list.add(0, url);
        write("history.txt", String.join("\n", list.subList(0, Math.min(list.size(), 500))));
    }

    private void choose(String title, String[] names, java.util.function.IntConsumer then) {
        new AlertDialog.Builder(this).setTitle(title).setItems(names, (d, i) -> then.accept(i)).show();
    }

    private void showHistory() {
        String[] urls = history().toArray(new String[0]);
        if (urls.length == 0) toast("No history yet");
        else choose("History", urls, i -> web.loadUrl(urls[i]));
    }

    private void showSettings() {
        choose("Settings", new String[]{"General", "Customization"}, section -> {
            if (section == 0) choose("General", new String[]{"Search engine", "Clear history", "Remove all bookmarks"}, i -> {
                if (i == 0) showEngines();
                else if (i == 1) write("history.txt", "");
                else new AlertDialog.Builder(this).setTitle("Remove all bookmarks?")
                        .setPositiveButton("Remove", (d, n) -> write("bookmarks.json", "[]"))
                        .setNegativeButton("Cancel", null).show();
            });
            else choose("Customization", new String[]{"Theme", "New tab background"}, i -> {
                if (i == 0) choose("Theme", new String[]{"System", "Light", "Dark"}, t -> {
                    write("theme.txt", new String[]{"system", "light", "dark"}[t]);
                    toast("Close and reopen openweb to apply");
                });
                else choose("New tab background", new String[]{"Default", "Sky", "Mint", "Peach", "Lavender"},
                        c -> write("background.txt", new String[]{"", "#cfe8ff", "#d4f2e1", "#ffe2cf", "#e6dcff"}[c]));
            });
        });
    }

    // Downloads the new APK and hands it to Android's installer, which asks the user to confirm.
    private void install(String version) {
        toast("Downloading update…");
        String action = java.util.UUID.randomUUID().toString();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                int status = intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -1);
                if (status == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION)
                    startActivity((Intent) intent.getParcelableExtra(Intent.EXTRA_INTENT));
                else if (status != android.content.pm.PackageInstaller.STATUS_SUCCESS) toast("Update wasn't installed");
            }
        };
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, new IntentFilter(action));
        new Thread(() -> {
            try {
                android.content.pm.PackageInstaller installer = getPackageManager().getPackageInstaller();
                int id = installer.createSession(new android.content.pm.PackageInstaller.SessionParams(
                        android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                try (android.content.pm.PackageInstaller.Session session = installer.openSession(id)) {
                    java.net.URL url = new java.net.URL("https://github.com/damarling/open-web/releases/download/v"
                            + version + "/open-web-android.apk");
                    try (java.io.InputStream in = url.openStream();
                         java.io.OutputStream out = session.openWrite("update", 0, -1)) {
                        byte[] buffer = new byte[65536];
                        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                        session.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    session.commit(PendingIntent.getBroadcast(this, id,
                            new Intent(action).setPackage(getPackageName()), flags).getIntentSender());
                }
            } catch (Exception e) {
                runOnUiThread(() -> toast("Update download failed"));
            }
        }).start();
    }

    private void go(String input) {
        String t = input.trim();
        if (t.isEmpty()) return;
        String url;
        if (t.matches("(?i)https?://.*")) url = t;
        else if (t.matches("[^\\s/]+\\.[A-Za-z]{2,}(:\\d+)?([/?#]\\S*)?")) url = "https://" + t;
        else url = searchTemplate().replace("%s", Uri.encode(t));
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
        else if (tabs.size() > 1) closeTab(web);
        else super.onBackPressed();
    }
}
