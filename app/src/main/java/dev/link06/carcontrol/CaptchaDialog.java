package dev.link06.carcontrol;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

@SuppressLint("SetJavaScriptEnabled")
final class CaptchaDialog extends Dialog {
    interface Callback {
        void onResult(JSONObject result) throws JSONException;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final JSONObject config;
    private final Callback callback;
    private WebView web;
    private boolean completed;

    CaptchaDialog(Context context, JSONObject config, Callback callback) {
        super(context);
        this.config = config;
        this.callback = callback;
        LinearLayout body = Ui.column(context);
        body.setPadding(Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16));
        body.addView(Ui.title(context, "官方安全验证"));
        TextView hint = Ui.text(context, "请在下方完成滑块验证。验证结果只发送给领克官方登录接口。", 12, Ui.MUTED);
        body.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        web = new WebView(context);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        body.addView(web, new LinearLayout.LayoutParams(-1, Ui.dp(context, 430)));
        TextView cancel = Ui.button(context, "取消");
        cancel.setOnClickListener(v -> dismiss());
        body.addView(cancel);
        setContentView(body);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !MainActivity.isOfficialCaptcha(request.getUrl().toString());
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    Toast.makeText(context, "人机验证页面加载失败", Toast.LENGTH_LONG).show();
                    dismiss();
                }
            }
        });
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void gt4Notify(String value) {
                main.post(() -> onNotify(value));
            }
        }, "JSInterface");
        setOnDismissListener(dialog -> {
            web.removeJavascriptInterface("JSInterface");
            web.stopLoading();
            web.destroy();
        });
    }

    private void onNotify(String value) {
        if (completed) return;
        try {
            JSONObject message = new JSONObject(value);
            String type = message.getString("type");
            if ("ready".equals(type)) {
                web.evaluateJavascript("window.jsBridge&&window.jsBridge.callback('showBox')", null);
            } else if ("result".equals(type)) {
                JSONObject result = message.getJSONObject("data");
                for (String name : new String[]{"lot_number", "captcha_output", "pass_token", "gen_time"}) {
                    String field = result.getString(name);
                    if (field.isEmpty() || field.length() > 4096) throw new JSONException("验证字段无效");
                }
                completed = true;
                callback.onResult(result);
                dismiss();
            } else if ("error".equals(type)) {
                Toast.makeText(getContext(), "验证失败，请重试", Toast.LENGTH_LONG).show();
                dismiss();
            } else if ("close".equals(type)) dismiss();
        } catch (Exception error) {
            if (!completed) Toast.makeText(getContext(), "验证结果无效", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void show() {
        super.show();
        try {
            String path = config.optString("resourcePath", "https://captcha4.geely.com/www/gt4-index.html");
            String captchaId = config.optString("captchaId");
            if (!MainActivity.isOfficialCaptcha(path) || captchaId.isEmpty()) throw new JSONException("验证配置无效");
            JSONObject data = new JSONObject().put("captchaId", captchaId)
                    .put("apiServers", new JSONArray().put(config.optString("apiServer", "https://captcha4.geely.com")))
                    .put("staticServers", new JSONArray().put(config.optString("staticServer", "https://captcha4.geely.com/www/js/")))
                    .put("protocol", "https://");
            web.loadUrl(Uri.parse(path).buildUpon().appendQueryParameter("data", data.toString()).build().toString());
        } catch (JSONException error) {
            Toast.makeText(getContext(), "人机验证配置无效", Toast.LENGTH_LONG).show();
            dismiss();
        }
    }
}
