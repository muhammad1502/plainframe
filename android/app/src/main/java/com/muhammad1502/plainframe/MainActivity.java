package com.muhammad1502.plainframe;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends ComponentActivity {
    // Served from the APK's assets on a private https origin, so the page gets a secure context
    // (crypto, wasm, DecompressionStream) without any network access.
    static final String HOST = "appassets.androidplatform.net";
    static final String START = "https://" + HOST + "/assets/www/index.html";
    private static final int PICK = 41;

    WebView web;
    FrameLayout root;
    // Disabled by default so the system handles back (and its predictive animation) when nothing is open.
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            handleBack();
        }
    };
    final List<Uri> shared = new ArrayList<>();
    private ValueCallback<Uri[]> pending;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.bg));
        // WebView ignores its own padding, so the insets go on a plain container around it.
        root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.bg));
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        applyInsets();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportZoom(false);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .addPathHandler("/shared/", this::serveShared)
                .build();

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!HOST.equals(u.getHost())) return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", null, null);
                return loader.shouldInterceptRequest(u);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return !HOST.equals(req.getUrl().getHost());
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pending != null) pending.onReceiveValue(null);
                pending = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(Intent.createChooser(i, "Choose photos or videos"), PICK);
                } catch (Exception e) {
                    pending = null;
                    return false;
                }
                return true;
            }
        });

        web.addJavascriptInterface(new Bridge(this), "PlainframeAndroid");
        takeShared(getIntent());
        web.loadUrl(START);
        getOnBackPressedDispatcher().addCallback(this, back);
    }

    // AndroidX compat calls work back to minSdk 29; the platform versions need API 30.
    private void applyInsets() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    // Back is only intercepted while the page has something to close (a sheet, or a tab other
    // than Files). The rest of the time the system handles it, including predictive back.
    void setBackEnabled(boolean enabled) {
        runOnUiThread(() -> back.setEnabled(enabled));
    }

    void haptic(String kind) {
        runOnUiThread(() -> {
            int c = HapticFeedbackConstants.VIRTUAL_KEY;
            if (Build.VERSION.SDK_INT >= 30) {
                if ("confirm".equals(kind)) c = HapticFeedbackConstants.CONFIRM;
                else if ("reject".equals(kind)) c = HapticFeedbackConstants.REJECT;
                else c = HapticFeedbackConstants.CLOCK_TICK;
            }
            web.performHapticFeedback(c);
        });
    }

    void setDark(boolean dark) {
        runOnUiThread(() -> {
            int bg = Color.parseColor(dark ? "#190207" : "#fff6f8");
            getWindow().getDecorView().setBackgroundColor(bg);
            root.setBackgroundColor(bg);
            web.setBackgroundColor(bg);
            WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            c.setAppearanceLightStatusBars(!dark);
            c.setAppearanceLightNavigationBars(!dark);
        });
    }

    private void handleBack() {
        web.evaluateJavascript("window.plainframeBack ? window.plainframeBack() : false", (r) -> {
            if (!"true".equals(r)) moveTaskToBack(true);
        });
    }


    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (takeShared(intent)) {
            web.evaluateJavascript("window.plainframeReceiveShared && window.plainframeReceiveShared()", null);
        }
    }

    private boolean takeShared(Intent intent) {
        if (intent == null) return false;
        String action = intent.getAction();
        List<Uri> uris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri u = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class);
            if (u != null) uris.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> list = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri.class);
            if (list != null) uris.addAll(list);
        }
        if (uris.isEmpty()) return false;
        synchronized (shared) {
            shared.clear();
            shared.addAll(uris);
        }
        return true;
    }

    // Streams a shared photo to the page at /shared/<index> so it never has to pass through a string.
    private WebResourceResponse serveShared(String path) {
        try {
            Uri u;
            synchronized (shared) {
                int i = Integer.parseInt(path);
                if (i < 0 || i >= shared.size()) return null;
                u = shared.get(i);
            }
            String type = getContentResolver().getType(u);
            InputStream in = getContentResolver().openInputStream(u);
            return new WebResourceResponse(type == null ? "application/octet-stream" : type, null, in);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || pending == null) return;
        Uri[] uris = null;
        if (result == RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null) {
                uris = new Uri[clip.getItemCount()];
                for (int i = 0; i < uris.length; i++) uris[i] = clip.getItemAt(i).getUri();
            } else if (data.getData() != null) {
                uris = new Uri[]{data.getData()};
            }
        }
        pending.onReceiveValue(uris);
        pending = null;
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("PlainframeAndroid");
            web.destroy();
        }
        super.onDestroy();
    }
}
