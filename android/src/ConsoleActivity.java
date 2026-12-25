package local.codexlink.universal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.*;
import android.widget.*;

import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.Collections;

/** Client for one user-configured portal at a time. No exported URL handler or JS bridge. */
public final class ConsoleActivity extends Activity {
    private static final int NAVY = Color.rgb(16, 24, 34);
    private static final int MINT = Color.rgb(112, 229, 193);
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout frame;
    private LinearLayout cover;
    private ProgressBar busy;
    private Button retry, changeAddress;
    private SharedPreferences settings;
    private AlertDialog editor;
    private TextView hint;
    private WebView browser;
    private Transfers transfers;
    private String mobileScript = "";
    private boolean loading, failed, resumed, switching;
    private int generation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawableResource(R.color.navy);
        frame = new FrameLayout(this);
        frame.setBackgroundColor(NAVY);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            frame.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(frame);
        transfers = new Transfers(this);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(getAssets().open("mobile.js"), "UTF-8"))) {
            StringBuilder code = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) code.append(line).append('\n');
            mobileScript = code.toString();
        } catch (IOException ignored) { /* Original layout still works. */ }
        makeCover();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        settings = getSharedPreferences("portal", MODE_PRIVATE);
        if (Portal.configure(settings.getString("address", ""))) connect();
        else {
            hint.setText("连接自己的 Codex 控制台");
            busy.setVisibility(View.GONE);
            retry.setVisibility(View.GONE);
            changeAddress.setText("设置电脑地址");
            editAddress();
        }
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(String text, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(3), 1);
        cover.addView(t);
        return t;
    }
    private void makeCover() {
        cover = new LinearLayout(this);
        cover.setBackgroundColor(NAVY);
        cover.setOrientation(LinearLayout.VERTICAL);
        cover.setGravity(Gravity.CENTER);
        cover.setPadding(dp(22), dp(8), dp(22), dp(8));
        cover.setClickable(true);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.mark);
        cover.addView(mark, dp(110), dp(110));
        label("Codex 随行", 26, Color.WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        hint = label("", 15, Color.rgb(185, 200, 214));
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hint.setPadding(0, dp(14), 0, dp(23));
        busy = new ProgressBar(this);
        cover.addView(busy, dp(28), dp(28));
        retry = new Button(this);
        retry.setText("重新连接");
        retry.setTextSize(16);
        retry.setTextColor(NAVY);
        retry.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(MINT);
        shape.setCornerRadius(dp(15));
        retry.setBackground(shape);
        retry.setOnClickListener(v -> connect());
        cover.addView(retry, dp(188), dp(50));
        changeAddress = new Button(this);
        changeAddress.setBackgroundColor(Color.TRANSPARENT);
        changeAddress.setText("更换电脑地址");
        changeAddress.setTextColor(MINT);
        changeAddress.setOnClickListener(v -> editAddress());
        cover.addView(changeAddress, dp(194), dp(54));
        frame.addView(cover, -1, -1);
    }

    private void editAddress() {
        if (switching || isDestroyed() || (editor != null && editor.isShowing())) return;
        if (transfers.busy()) {
            Toast.makeText(this, "请等待文件操作完成", Toast.LENGTH_SHORT).show();
            return;
        }
        String current = settings.getString("address", "");
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(23), dp(12), dp(23), 0);
        TextView note = new TextView(this);
        note.setText("请输入你信任的控制台完整网址。支持 HTTPS 或 Tailscale 的 .ts.net 私有地址。");
        note.setTextSize(14);
        note.setLineSpacing(dp(3), 1);
        group.addView(note);
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(true);
        field.setTextSize(15);
        field.setHint("http://pc.example.ts.net:8788/");
        field.setText(current);
        field.setSelectAllOnFocus(true);
        field.setContentDescription("电脑端控制台网址");
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setMinHeight(dp(56));
        group.addView(field);
        TextView info = new TextView(this);
        info.setTextSize(12);
        info.setText(current.isEmpty() ? "网址仅保存在本机。请勿在网址中填写密码。"
                : "切换地址会清除本应用的登录状态和未发送的草稿，电脑上的任务不受影响。");
        group.addView(info);
        editor = new AlertDialog.Builder(this)
                .setTitle("连接电脑").setView(group)
                .setPositiveButton("保存并连接", null)
                .setNegativeButton("取消", null).create();
        editor.setOnShowListener(d -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String address = Portal.normalize(field.getText().toString());
            if (address == null) {
                field.setError("请输入 HTTPS 或 http://主机名.ts.net:端口/，不含路径或参数");
                return;
            }
            editor.dismiss();
            if (address.equals(current) && browser != null && !failed && !loading) return;
            if (current.isEmpty() || address.equals(current)) {
                saveAddress(address);
                return;
            }
            new AlertDialog.Builder(this).setTitle("切换到这台电脑？")
                    .setMessage(address + "\n\n切换后需要重新登录，未发送的内容会丢失。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("切换", (dialog, which) -> switchAddress(address)).show();
        }));
        editor.show();
    }

    private void saveAddress(String address) {
        if (!Portal.configure(address)) return;
        settings.edit().putString("address", Portal.homeUrl()).apply();
        changeAddress.setText("更换电脑地址");
        changeAddress.setEnabled(true);
        switching = false;
        connect();
    }

    private void switchAddress(String address) {
        if (switching || transfers.busy()) return;
        switching = true;
        ++generation;
        failed = loading = false;
        cover.setVisibility(View.VISIBLE);
        changeAddress.setEnabled(false);
        retry.setVisibility(View.GONE);
        busy.setVisibility(View.VISIBLE);
        hint.setText("正在切换电脑");
        if (browser != null) {
            WebView previous = browser;
            browser = null;
            previous.stopLoading();
            previous.clearHistory();
            previous.clearCache(true);
            frame.removeView(previous);
            previous.destroy();
        }
        if (WebView.getCurrentWebViewPackage() == null) { saveAddress(address); return; }
        WebStorage.getInstance().deleteAllData();
        CookieManager.getInstance().removeAllCookies(ignored -> {
            if (isDestroyed() || isFinishing()) return;
            CookieManager.getInstance().flush();
            saveAddress(address);
        });
    }

    private void connect() {
        if (loading || switching || isDestroyed() || Portal.homeUrl() == null) return;
        loading = true;
        failed = false;
        final int token = ++generation;
        cover.setVisibility(View.VISIBLE);
        retry.setVisibility(View.GONE);
        busy.setVisibility(View.VISIBLE);
        hint.setText("正在连接电脑\n" + Portal.homeUrl());
        if (browser == null) {
            if (WebView.getCurrentWebViewPackage() == null) {
                fail("请先启用或更新系统 WebView");
                return;
            }
            buildBrowser();
        }
        browser.setVisibility(View.INVISIBLE);
        browser.loadUrl(Portal.homeUrl());
        main.postDelayed(() -> {
            if (loading && token == generation) {
                fail("暂时连不上电脑\n请检查网址、网络和电脑端服务");
            }
        }, 20000);
    }
    private void fail(String reason) {
        if (isFinishing() || isDestroyed() || failed) return;
        ++generation;
        loading = false;
        failed = true;
        if (browser != null) {
            browser.stopLoading();
            browser.setVisibility(View.INVISIBLE);
        }
        cover.setVisibility(View.VISIBLE);
        hint.setText(reason);
        busy.setVisibility(View.GONE);
        retry.setVisibility(View.VISIBLE);
    }
    private void ready(WebView v, int token) {
        if (token != generation || !loading || v != browser || !Portal.home(v.getUrl())) return;
        v.evaluateJavascript("!!document.querySelector('.login-page,.main-column')", result -> {
            if (token != generation || !loading || v != browser) return;
            if (!"true".equals(result)) {
                main.postDelayed(() -> ready(v, token), 180);
                return;
            }
            loading = false;
            v.evaluateJavascript(mobileScript, null);
            cover.setVisibility(View.GONE);
            v.setVisibility(View.VISIBLE);
            v.requestFocus();
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void buildBrowser() {
        WebView v = new WebView(this);
        browser = v;
        v.setBackgroundColor(NAVY);
        v.setSaveEnabled(false);
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings prefs = v.getSettings();
        prefs.setJavaScriptEnabled(true);
        prefs.setDomStorageEnabled(true);
        prefs.setAllowFileAccess(false);
        // Let the file chooser read a user-granted content URI. Direct navigation
        // and subresource requests are still restricted to Portal below.
        prefs.setAllowContentAccess(true);
        prefs.setAllowFileAccessFromFileURLs(false);
        prefs.setAllowUniversalAccessFromFileURLs(false);
        prefs.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        prefs.setJavaScriptCanOpenWindowsAutomatically(false);
        prefs.setSupportMultipleWindows(false);
        prefs.setTextZoom(100);
        prefs.setDefaultTextEncodingName("UTF-8");
        prefs.setUserAgentString(prefs.getUserAgentString() + " CodexLink-Universal/1.1");
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(v, false);
        v.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest r) {
                String dest = r.getUrl().toString();
                if (!r.isForMainFrame()) return true;
                if (Portal.home(dest)) return false;
                if (r.hasGesture() && Portal.download(dest)) transfers.save(dest);
                else if (r.hasGesture() && Portal.external(dest)) external(dest);
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest r) {
                String dest = r.getUrl().toString();
                if (r.isForMainFrame() ? Portal.home(dest) : Portal.local(dest)) return null;
                return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden",
                    Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (Portal.home(url)) ready(view, generation);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && view == browser && loading)
                    fail("暂时连不上电脑\n请检查网址、网络和电脑端服务");
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest r, WebResourceResponse e) {
                if (r.isForMainFrame() && view == browser && loading)
                    fail("电脑端服务暂不可用，请稍后重试");
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail info) {
                if (view == browser) {
                    browser = null;
                    frame.removeView(view);
                    view.destroy();
                    fail("页面已被系统关闭，重新连接即可继续");
                }
                return true;
            }
        });
        v.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                return view == browser && Portal.home(view.getUrl()) && transfers.choose(cb, params);
            }
        });
        v.setDownloadListener((url, ua, disposition, type, length) -> {
            if (Portal.download(url)) transfers.save(url);
            else Toast.makeText(this,"请从文件预览页点下载",Toast.LENGTH_SHORT).show();
        });
        frame.addView(v, 0, new FrameLayout.LayoutParams(-1, -1));
    }
    private void external(String dest) {
        Uri link = Uri.parse(dest);
        new AlertDialog.Builder(this)
            .setTitle("用浏览器打开外部链接？").setMessage(link.getHost())
            .setNegativeButton("取消", null)
            .setPositiveButton("打开", (dialog, which) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE));
                } catch (ActivityNotFoundException error) {
                    Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
                }
            }).show();
    }

    // Close the topmost sheet first. Do not reload a conversation or lose its draft.
    private static final String BACK =
        "(()=>{const visible=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';"
        + "const modal=[...document.querySelectorAll('dialog[open],[role=dialog]')].filter(visible).pop();"
        + "if(modal){const x=modal.querySelector('button[title=\"关闭\"],button[aria-label^=\"关闭\"]');"
        + "if(x&&!x.disabled)x.click();else document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));return true;}"
        + "const btn=document.querySelector('.context-mobile.open button[aria-label=\"关闭上下文\"],.drawer.open button[aria-label=\"关闭侧栏\"]');"
        + "if(visible(btn)){btn.click();return true;}return false;})()";

    private void back() {
        if (browser == null || failed || loading) { moveTaskToBack(true); return; }
        browser.evaluateJavascript(BACK, handled -> {
            if (!"true".equals(handled) && resumed && !isDestroyed() && !isFinishing()) {
                new AlertDialog.Builder(this).setTitle("当前电脑")
                        .setMessage(Portal.homeUrl())
                        .setNeutralButton("更换地址", (d, w) -> editAddress())
                        .setNegativeButton("取消", null)
                        .setPositiveButton("返回桌面", (d, w) -> moveTaskToBack(true)).show();
            }
        });
    }
    @Override public void onBackPressed() { back(); }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        transfers.result(request, result, data);
    }
    @Override protected void onPause() {
        resumed = false;
        if (browser != null) {
            browser.onPause();
            CookieManager.getInstance().flush();
        }
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (browser != null) browser.onResume();
        if (failed && (editor == null || !editor.isShowing())) connect();
    }
    @Override protected void onDestroy() {
        ++generation;
        main.removeCallbacksAndMessages(null);
        transfers.close();
        if (browser != null) {
            frame.removeView(browser);
            browser.destroy();
            browser = null;
        }
        super.onDestroy();
    }
}
