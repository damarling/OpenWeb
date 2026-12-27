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
    private LinearLayout root, bar;
    private int themeRes;
    private ProgressBar progress;
    private final Map<WebView, String> groups = new HashMap<>();
    private static final String[] GROUPS = {"Red", "Blue", "Green", "Yellow", "Purple", "No group"};

    @Override protected void onCreate(Bundle state) {
        String theme = read("theme.txt", "system");
        setTheme(themeRes = theme.equals("light") ? android.R.style.Theme_DeviceDefault_Light_NoActionBar
                : theme.equals("dark") ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_DayNight);
        super.onCreate(state);
        getWindow().setTitle("OpenWeb");
        if (getActionBar() != null) getActionBar().hide();

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });

        bar = new LinearLayout(this);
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
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setVisibility(View.INVISIBLE);
        placeBar();
        setContentView(root);
        if (!isPrivate() && state == null) removePrivateLeftovers();
        List<String> saved = state == null ? null : state.getStringArrayList("urls");
        if (saved == null) newTab(getIntent().getDataString());
        else {
            int current = state.getInt("current");
            for (String url : saved) newTab(url.isEmpty() ? null : url);
            List<String> names = state.getStringArrayList("groups");
            for (int i = 0; names != null && i < names.size(); i++)
                if (!names.get(i).isEmpty()) groups.put(tabs.get(i), names.get(i));
            select(tabs.get(current));
        }
        if (state == null && !isPrivate()) checkForUpdates();
    }

    private void checkForUpdates() {
        new Thread(() -> {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                        "https://api.github.com/repos/damarling/openweb/releases/latest").openConnection();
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
                    new AlertDialog.Builder(this).setTitle("OpenWeb " + latest + " is available")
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
        b.setTextSize(24);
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
        w.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int percent) {
                if (v == web) showProgress(percent);
            }
        });
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = String.valueOf(r.getUrl().getScheme());
                String from = v.getUrl();
                if (scheme.equals("openweb") && r.hasGesture() && (from == null || !from.startsWith("http"))) {
                    if ("add".equals(r.getUrl().getHost())) addShortcut(v);
                    else removeShortcut(v);
                    return true;
                }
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
            showHome(w);
            address.requestFocus();
        }
    }

    private void select(WebView w) {
        web = w;
        for (WebView t : tabs) t.setVisibility(t == w ? View.VISIBLE : View.GONE);
        tabsButton.setText(String.valueOf(tabs.size()));
        address.clearFocus();
        showUrl();
        showProgress(w.getProgress());
    }

    // The bar is only visible while a page is loading.
    private void showProgress(int percent) {
        progress.setProgress(percent);
        progress.setVisibility(percent > 0 && percent < 100 ? View.VISIBLE : View.INVISIBLE);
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
        groups.remove(old);
        pages.removeView(old);
        old.destroy();
        if (tabs.isEmpty() && isPrivate()) finish();
        else if (tabs.isEmpty()) newTab(null);
        else select(old == web ? tabs.get(Math.min(i, tabs.size() - 1)) : web);
    }

    private org.json.JSONArray shortcuts() {
        try {
            return new org.json.JSONArray(read("shortcuts.json", "[]"));
        } catch (org.json.JSONException e) {
            return new org.json.JSONArray();
        }
    }

    private void showHome(WebView w) {
        boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;
        String theme = read("theme.txt", "system");
        if (!theme.equals("system")) dark = theme.equals("dark");
        String bg = read("background.txt", ""), card = dark ? "#222" : "#fff", ink = dark ? "#fff" : "#000";
        String style = "background:" + (bg.startsWith("#") ? bg : dark ? "#000" : "#fff");
        if (bg.equals("image")) {
            try (java.io.InputStream in = openFileInput("background.jpg")) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
                style = "background:url(data:image/jpeg;base64," + android.util.Base64.encodeToString(bytes.toByteArray(),
                        android.util.Base64.NO_WRAP) + ") center/cover fixed";
            } catch (java.io.IOException e) {
                // No saved picture: keep the plain color.
            }
        }
        StringBuilder html = new StringBuilder("<title>New tab</title><meta name=viewport content='width=device-width'>"
                + "<style>html{min-height:100%;" + style + "}body{font-family:sans-serif;text-align:center;padding-top:14vh}"
                + "a,h1{display:inline-block;background:" + card + ";color:" + ink + ";padding:10px 14px;margin:5px;border-radius:12px;text-decoration:none}</style>"
                + "<img width=130 src='" + (dark ? "logo_dark.png" : "logo_light.png") + "'><br><h1>OpenWeb</h1><div>");
        org.json.JSONArray list = shortcuts();
        for (int i = 0; i < list.length(); i++) {
            org.json.JSONObject s = list.optJSONObject(i);
            html.append("<a href='").append(android.text.TextUtils.htmlEncode(s.optString("url"))).append("'>")
                    .append(android.text.TextUtils.htmlEncode(s.optString("name"))).append("</a>");
        }
        html.append("</div><a href='openweb://add'>+ Add shortcut</a>");
        if (list.length() > 0) html.append("<a href='openweb://remove'>Remove</a>");
        w.loadDataWithBaseURL("file:///android_res/drawable/", html.toString(), "text/html", "utf-8", null);
    }

    private void addShortcut(WebView home) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText name = new EditText(this), url = new EditText(this);
        name.setHint("Name");
        name.setSingleLine();
        url.setHint("example.com");
        url.setSingleLine();
        form.addView(name);
        form.addView(url);
        new AlertDialog.Builder(this).setTitle("Add shortcut").setView(form)
                .setPositiveButton("Add", (d, i) -> {
                    String u = url.getText().toString().trim();
                    if (!u.matches("(?i)https?://.*")) u = "https://" + u;
                    String host = Uri.parse(u).getHost(), n = name.getText().toString().trim();
                    if (host == null || !host.contains(".")) {
                        toast("Enter a website address");
                        return;
                    }
                    try {
                        write("shortcuts.json", shortcuts().put(new org.json.JSONObject()
                                .put("name", n.isEmpty() ? host : n).put("url", u)).toString());
                    } catch (org.json.JSONException e) {
                        toast("Couldn't save");
                    }
                    showHome(home);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void removeShortcut(WebView home) {
        org.json.JSONArray list = shortcuts();
        String[] names = new String[list.length()];
        for (int i = 0; i < names.length; i++) names[i] = list.optJSONObject(i).optString("name");
        choose("Remove shortcut", names, i -> {
            list.remove(i);
            write("shortcuts.json", list.toString());
            showHome(home);
        });
    }

    private void pickImage() {
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 1);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1 || result != RESULT_OK || data == null || data.getData() == null) return;
        try (java.io.OutputStream out = openFileOutput("background.jpg", MODE_PRIVATE)) {
            android.graphics.Bitmap picture = android.graphics.ImageDecoder.decodeBitmap(
                    android.graphics.ImageDecoder.createSource(getContentResolver(), data.getData()), (decoder, info, source) -> {
                        int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        decoder.setTargetSampleSize(Math.max(1, longest / 1200));
                        decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out);
            write("background.txt", "image");
            toast("Background set. Open a new tab to see it");
        } catch (java.io.IOException e) {
            toast("Couldn't use that picture");
        }
    }

    // Keeps the open tabs when the screen is rebuilt, such as after a theme change.
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        ArrayList<String> urls = new ArrayList<>();
        for (WebView t : tabs) {
            String url = t.getUrl();
            urls.add(url != null && url.startsWith("http") ? url : "");
        }
        out.putStringArrayList("urls", urls);
        ArrayList<String> names = new ArrayList<>();
        for (WebView t : tabs) names.add(groups.getOrDefault(t, ""));
        out.putStringArrayList("groups", names);
        out.putInt("current", tabs.indexOf(web));
    }

    private void placeBar() {
        root.removeView(progress);
        root.removeView(bar);
        int at = read("bar.txt", "top").equals("bottom") ? root.getChildCount() : 0;
        root.addView(progress, at, new LinearLayout.LayoutParams(-1, Math.round(4 * getResources().getDisplayMetrics().density)));
        root.addView(bar, at + 1);
    }

    // A full-screen page with a back arrow. Returns the column to fill.
    private LinearLayout page(Dialog dialog, String title) {
        LinearLayout screen = new LinearLayout(dialog.getContext()), list = new LinearLayout(dialog.getContext());
        screen.setOrientation(LinearLayout.VERTICAL);
        list.setOrientation(LinearLayout.VERTICAL);
        screen.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        screen.addView(row(dialog, "←  " + title, 22, v -> dialog.dismiss()));
        ScrollView scroll = new ScrollView(dialog.getContext());
        scroll.addView(list);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(screen);
        return list;
    }

    private TextView row(Dialog dialog, String text, int size, View.OnClickListener click) {
        TextView t = new TextView(dialog.getContext());
        t.setText(text);
        t.setTextSize(size);
        t.setPadding(48, 36, 48, 36);
        t.setOnClickListener(click);
        return t;
    }

    private void showTabs() {
        Dialog dialog = new Dialog(this, themeRes);
        fillTabs(page(dialog, isPrivate() ? "Private tabs" : "Tabs"), dialog);
        dialog.show();
    }

    private void fillTabs(LinearLayout list, Dialog dialog) {
        list.removeAllViews();
        list.addView(row(dialog, "Hold a tab to group it", 13, null));
        list.addView(row(dialog, "+  New tab", 18, v -> { dialog.dismiss(); newTab(null); }));
        List<WebView> ordered = new ArrayList<>(tabs);
        ordered.sort(Comparator.comparing((WebView t) -> groups.getOrDefault(t, "")));
        String last = "";
        for (WebView t : ordered) {
            String group = groups.getOrDefault(t, "");
            if (!group.equals(last)) list.addView(row(dialog, group.toUpperCase(Locale.ROOT) + " GROUP", 13, null));
            last = group;
            String url = t.getUrl(), title = t.getTitle();
            boolean blank = url == null || !url.startsWith("http");
            String name = blank || title == null || title.isEmpty() ? "New tab" : title;
            LinearLayout line = new LinearLayout(dialog.getContext());
            TextView label = row(dialog, (t == web ? "● " : "") + name + (blank ? "" : "\n" + Uri.parse(url).getHost()), 16,
                    v -> { select(t); dialog.dismiss(); });
            label.setMaxLines(2);
            label.setOnLongClickListener(v -> {
                choose("Tab group", GROUPS, i -> {
                    if (i == GROUPS.length - 1) groups.remove(t);
                    else groups.put(t, GROUPS[i]);
                    fillTabs(list, dialog);
                });
                return true;
            });
            line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(row(dialog, "✕", 18, v -> {
                closeTab(t);
                if (isFinishing()) dialog.dismiss();
                else fillTabs(list, dialog);
            }));
            list.addView(line);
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
        List<String> items = history();
        items.add(0, "⬇  Downloads");
        String[] rows = items.toArray(new String[0]);
        choose("History", rows, i -> {
            if (i == 0) showDownloads();
            else web.loadUrl(rows[i]);
        });
    }

    private void showDownloads() {
        String[] names = read("downloads.txt", "").split("\n");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Downloads");
        if (names[0].isEmpty()) dialog.setMessage("No downloads yet");
        else dialog.setItems(names, (d, i) -> startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)));
        dialog.show();
    }

    private void showSettings() {
        Dialog dialog = new Dialog(this, themeRes);
        LinearLayout list = page(dialog, "Settings");
        list.addView(row(dialog, "GENERAL", 13, null));
        list.addView(row(dialog, "Search engine", 18, v -> showEngines()));
        list.addView(row(dialog, "Set as default browser", 18, v -> {
            android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
            if (roles.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER)) toast("OpenWeb is already your default browser");
            else startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER), 2);
        }));
        list.addView(row(dialog, "Clear history", 18, v -> { write("history.txt", ""); write("downloads.txt", ""); toast("History cleared"); }));
        list.addView(row(dialog, "Remove all bookmarks", 18, v -> new AlertDialog.Builder(this)
                .setTitle("Remove all bookmarks?")
                .setPositiveButton("Remove", (d, n) -> write("bookmarks.json", "[]"))
                .setNegativeButton("Cancel", null).show()));
        list.addView(row(dialog, "CUSTOMIZATION", 13, null));
        list.addView(row(dialog, "Address bar position", 18, v ->
                choose("Address bar", new String[]{"Top", "Bottom"}, i -> {
                    write("bar.txt", i == 0 ? "top" : "bottom");
                    placeBar();
                })));
        list.addView(row(dialog, "Theme", 18, v ->
                choose("Theme", new String[]{"System", "Light", "Dark"}, i -> {
                    write("theme.txt", new String[]{"system", "light", "dark"}[i]);
                    dialog.dismiss();
                    recreate();
                })));
        list.addView(row(dialog, "New tab background", 18, v ->
                choose("New tab background", new String[]{"Default", "Sky", "Mint", "Peach", "Lavender", "Custom image…"}, i -> {
                    if (i == 5) pickImage();
                    else write("background.txt", new String[]{"", "#cfe8ff", "#d4f2e1", "#ffe2cf", "#e6dcff"}[i]);
                })));
        dialog.show();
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
                android.content.pm.PackageInstaller.SessionParams params = new android.content.pm.PackageInstaller.SessionParams(
                        android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                // Lets Android skip the confirmation once OpenWeb has installed itself before.
                if (Build.VERSION.SDK_INT >= 31)
                    params.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = installer.createSession(params);
                try (android.content.pm.PackageInstaller.Session session = installer.openSession(id)) {
                    java.net.URL url = new java.net.URL("https://github.com/damarling/openweb/releases/download/v"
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

    // Save sign-in cookies to disk as soon as the app leaves the screen.
    @Override protected void onPause() {
        super.onPause();
        if (!isPrivate()) CookieManager.getInstance().flush();
    }

    // If the app was killed during private browsing, delete what it left behind.
    private void removePrivateLeftovers() {
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        for (ActivityManager.RunningAppProcessInfo p : manager.getRunningAppProcesses())
            if (p.processName.endsWith(":private")) return;
        for (java.io.File dir : new java.io.File[]{getDataDir(), getCacheDir()}) {
            java.io.File[] children = dir.listFiles();
            if (children == null) continue;
            for (java.io.File child : children) {
                String name = child.getName().toLowerCase(Locale.ROOT);
                if (name.contains("webview") && name.contains("private")) delete(child);
            }
        }
    }

    private static void delete(java.io.File file) {
        java.io.File[] children = file.listFiles();
        if (children != null) for (java.io.File child : children) delete(child);
        file.delete();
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
        if (!isPrivate()) write("downloads.txt", name + "\n" + read("downloads.txt", ""));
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
