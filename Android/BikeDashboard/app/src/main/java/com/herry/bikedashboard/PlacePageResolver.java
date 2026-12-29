package com.herry.bikedashboard;

import android.app.Activity;
import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.webkit.RenderProcessGoneDetail;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/** Foreground, user-visible browser for the selected Google Maps place.
 * This reads only the address-bar URL, no HTML, hidden APIs or JavaScript bridge.
 * No GPS permission is requested. No route is started here. */
public final class PlacePageResolver {
    private PlacePageResolver() {}

    public static Dialog open(Activity activity, String original,
                              Consumer<DestinationInput.Result> onPin,
                              Runnable onCancel, Runnable onExternal) {
        String start = PlacePagePin.startLink(original);
        if (start == null) throw new IllegalArgumentException("Not a supported place identifier");
        Dialog dialog = new Dialog(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        TextView status = new TextView(activity);
        status.setText("Loading the selected Google Maps place. Verify the place before using its pin.");
        root.addView(status);
        Button use = new Button(activity);
        use.setText("Use verified destination pin");
        use.setEnabled(false);
        root.addView(use);
        Button external = new Button(activity);
        external.setText("Open in Chrome instead");
        root.addView(external);
        Button cancel = new Button(activity);
        cancel.setText("Cancel");
        root.addView(cancel);

        WebView web = new WebView(activity);
        root.addView(web, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        Handler handler = new Handler(Looper.getMainLooper());
        boolean[] finished = {false};
        boolean[] disposed = {false};
        Runnable dispose = () -> {
            if (disposed[0]) return;
            disposed[0] = true;
            handler.removeCallbacksAndMessages(null);
            root.removeView(web);
            try { web.destroy(); } catch (RuntimeException ignoredDestroy) {}
        };
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // A WebView renderer can exit on memory pressure; close only this dialog.
                dispose.run();
                dialog.dismiss();
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !DestinationInput.allowed(request.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !DestinationInput.allowed(url);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame())
                    status.setText("Map page failed to load. Use Chrome instead and copy its loaded address.");
            }
        });
        final long created = SystemClock.elapsedRealtime();
        Runnable poll = new Runnable() {
            @Override public void run() {
                if (disposed[0]) return;
                DestinationInput.Result p = PlacePagePin.match(original, web.getUrl());
                use.setEnabled(p != null);
                if (p != null) {
                    status.setText("Original place ID matches. Pin: " + p.query.substring(4)
                        + ". Verify the displayed place, then use this pin.");
                } else if (SystemClock.elapsedRealtime() - created > 20000) {
                    status.setText("No exact pin yet. Wait for the page or open Chrome instead; never use the map centre.");
                }
                handler.postDelayed(this, 400);
            }
        };
        use.setOnClickListener(v -> {
            DestinationInput.Result pin = PlacePagePin.match(original, web.getUrl());
            if (pin == null) { use.setEnabled(false); return; }
            finished[0] = true;
            dialog.dismiss();
            onPin.accept(pin);
        });
        external.setOnClickListener(v -> {
            finished[0] = true;
            dialog.dismiss();
            onExternal.run();
        });
        cancel.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(root);
        dialog.setOnDismissListener(ignored -> {
            if (!disposed[0]) {
                try { web.stopLoading(); } catch (RuntimeException ignoredStop) {}
                dispose.run();
            }
            if (!finished[0]) onCancel.run();
        });
        try {
            dialog.show();
            if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            web.loadUrl(start);
            handler.post(poll);
        } catch (RuntimeException | LinkageError e) {
            finished[0] = true;
            if (dialog.isShowing()) dialog.dismiss();
            else dispose.run();
            throw e;
        }
        return dialog;
    }
}
