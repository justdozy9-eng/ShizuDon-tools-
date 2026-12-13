package id.shizukunext.toolkit;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class MainActivity extends AppCompatActivity {

    private static final int SHIZUKU_PERMISSION_CODE = 10042;
    private WebView webView;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> checkAndPushShizukuStatus();
    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> checkAndPushShizukuStatus();

    private final Shizuku.OnRequestPermissionResultListener permissionResultListener =
            (requestCode, grantResult) -> {
                if (requestCode == SHIZUKU_PERMISSION_CODE) {
                    boolean granted = (grantResult == PackageManager.PERMISSION_GRANTED);
                    pushEventToJs("onShizukuPermissionResult", granted ? "true" : "false");
                    checkAndPushShizukuStatus();
                }
            };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webview);
        webView.setBackgroundColor(Color.parseColor("#040508"));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        webView.addJavascriptInterface(new ShizukuBridge(), "AndroidShizuku");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                checkAndPushShizukuStatus();
                pushDeviceTelemetry();
            }
        });

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        Shizuku.addRequestPermissionResultListener(permissionResultListener);

        webView.loadUrl("file:///android_asset/index.html");
    }

    private void configureSystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(Color.parseColor("#040508"));
        window.setNavigationBarColor(Color.parseColor("#040508"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(
                        0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                );
            }
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkAndPushShizukuStatus();
        pushDeviceTelemetry();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener);
        Shizuku.removeBinderDeadListener(binderDeadListener);
        Shizuku.removeRequestPermissionResultListener(permissionResultListener);
        executor.shutdownNow();
        super.onDestroy();
    }

    private boolean isShizukuAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isShizukuGranted() {
        if (!isShizukuAlive()) return false;
        try {
            if (Shizuku.isPreV11()) {
                return checkCallingOrSelfPermission("moe.shizuku.manager.permission.API_V23")
                        == PackageManager.PERMISSION_GRANTED;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void checkAndPushShizukuStatus() {
        boolean alive = isShizukuAlive();
        boolean granted = isShizukuGranted();
        int uid = alive ? Shizuku.getUid() : -1;
        int version = alive ? Shizuku.getVersion() : -1;

        try {
            JSONObject obj = new JSONObject();
            obj.put("alive", alive);
            obj.put("granted", granted);
            obj.put("uid", uid);
            obj.put("version", version);
            obj.put("device", Build.MODEL);
            obj.put("androidVersion", Build.VERSION.RELEASE);
            pushEventToJs("onShizukuStatus", JSONObject.quote(obj.toString()));
        } catch (JSONException ignored) {
        }
    }

    private void pushDeviceTelemetry() {
        executor.execute(() -> {
            try {
                JSONObject info = new JSONObject();
                info.put("model", Build.MODEL);
                info.put("manufacturer", Build.MANUFACTURER);
                info.put("device", Build.DEVICE);
                info.put("sdk", Build.VERSION.SDK_INT);
                info.put("release", Build.VERSION.RELEASE);
                info.put("abi", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "arm64-v8a");
                pushEventToJs("onDeviceTelemetry", JSONObject.quote(info.toString()));
            } catch (JSONException ignored) {
            }
        });
    }

    private void pushEventToJs(String jsFn, String argExpr) {
        mainHandler.post(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if (window." + jsFn + ") window." + jsFn + "(" + argExpr + ");", null);
            }
        });
    }

    private String executeViaShizukuShell(String command) throws Exception {
        if (!isShizukuAlive()) {
            throw new IllegalStateException("Layanan Shizuku / Shizuku Next belum aktif.");
        }
        if (!isShizukuGranted()) {
            throw new SecurityException("Izin Shizuku belum diberikan ke aplikasi ini.");
        }

        Method newProcessMethod = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class
        );
        newProcessMethod.setAccessible(true);
        Object remoteProcess = newProcessMethod.invoke(
                null, new String[]{"sh", "-c", command}, null, "/"
        );

        Method getInputStream = remoteProcess.getClass().getMethod("getInputStream");
        Method getErrorStream = remoteProcess.getClass().getMethod("getErrorStream");
        Method waitFor = remoteProcess.getClass().getMethod("waitFor");
        Method exitValue = remoteProcess.getClass().getMethod("exitValue");

        android.os.ParcelFileDescriptor stdoutFd =
                (android.os.ParcelFileDescriptor) getInputStream.invoke(remoteProcess);
        android.os.ParcelFileDescriptor stderrFd =
                (android.os.ParcelFileDescriptor) getErrorStream.invoke(remoteProcess);

        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new android.os.ParcelFileDescriptor.AutoCloseInputStream(stdoutFd)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append("\n");
            }
        }

        StringBuilder err = new StringBuilder();
        try (BufferedReader errReader = new BufferedReader(
                new InputStreamReader(new android.os.ParcelFileDescriptor.AutoCloseInputStream(stderrFd)))) {
            String line;
            while ((line = errReader.readLine()) != null) {
                err.append(line).append("\n");
            }
        }

        waitFor.invoke(remoteProcess);
        int code = (int) exitValue.invoke(remoteProcess);

        JSONObject result = new JSONObject();
        result.put("exitCode", code);
        result.put("stdout", out.toString().trim());
        result.put("stderr", err.toString().trim());
        return result.toString();
    }

    public class ShizukuBridge {

        @JavascriptInterface
        public String getStatus() {
            boolean alive = isShizukuAlive();
            boolean granted = isShizukuGranted();
            try {
                JSONObject obj = new JSONObject();
                obj.put("alive", alive);
                obj.put("granted", granted);
                obj.put("uid", alive ? Shizuku.getUid() : -1);
                obj.put("version", alive ? Shizuku.getVersion() : -1);
                obj.put("model", Build.MODEL);
                obj.put("release", Build.VERSION.RELEASE);
                return obj.toString();
            } catch (JSONException e) {
                return "{\"alive\":false,\"granted\":false}";
            }
        }

        @JavascriptInterface
        public void requestPermission() {
            mainHandler.post(() -> {
                try {
                    if (!isShizukuAlive()) {
                        Toast.makeText(MainActivity.this,
                                "Shizuku / Shizuku Next belum berjalan!", Toast.LENGTH_SHORT).show();
                        checkAndPushShizukuStatus();
                        return;
                    }
                    if (Shizuku.isPreV11()) {
                        requestPermissions(
                                new String[]{"moe.shizuku.manager.permission.API_V23"},
                                SHIZUKU_PERMISSION_CODE
                        );
                    } else {
                        if (Shizuku.shouldShowRequestPermissionRationale()) {
                            Toast.makeText(MainActivity.this,
                                    "Izinkan akses Shizuku untuk menjalankan perintah shell.", Toast.LENGTH_SHORT).show();
                        }
                        Shizuku.requestPermission(SHIZUKU_PERMISSION_CODE);
                    }
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this,
                            "Gagal meminta izin Shizuku: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void runCommandAsync(String requestId, String command) {
            executor.execute(() -> {
                try {
                    String payload = executeViaShizukuShell(command);
                    JSONObject wrapper = new JSONObject();
                    wrapper.put("requestId", requestId);
                    wrapper.put("command", command);
                    wrapper.put("ok", true);
                    wrapper.put("data", new JSONObject(payload));
                    pushEventToJs("onCommandResult", JSONObject.quote(wrapper.toString()));
                } catch (Throwable t) {
                    try {
                        JSONObject wrapper = new JSONObject();
                        wrapper.put("requestId", requestId);
                        wrapper.put("command", command);
                        wrapper.put("ok", false);
                        wrapper.put("error", t.getMessage() != null ? t.getMessage() : "Error tidak diketahui");
                        pushEventToJs("onCommandResult", JSONObject.quote(wrapper.toString()));
                    } catch (JSONException ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void runBatchAsync(String requestId, String commandsJsonArray) {
            executor.execute(() -> {
                JSONArray results = new JSONArray();
                int successCount = 0;
                int failCount = 0;
                try {
                    JSONArray cmds = new JSONArray(commandsJsonArray);
                    for (int i = 0; i < cmds.length(); i++) {
                        String cmd = cmds.optString(i, "").trim();
                        if (cmd.isEmpty()) continue;
                        JSONObject item = new JSONObject();
                        item.put("command", cmd);
                        try {
                            String raw = executeViaShizukuShell(cmd);
                            JSONObject parsed = new JSONObject(raw);
                            int code = parsed.optInt("exitCode", -1);
                            boolean ok = (code == 0);
                            if (ok) successCount++; else failCount++;
                            item.put("ok", ok);
                            item.put("exitCode", code);
                            item.put("stdout", parsed.optString("stdout", ""));
                            item.put("stderr", parsed.optString("stderr", ""));
                        } catch (Throwable ex) {
                            failCount++;
                            item.put("ok", false);
                            item.put("exitCode", -1);
                            item.put("stdout", "");
                            item.put("stderr", ex.getMessage() != null ? ex.getMessage() : "Gagal");
                        }
                        results.put(item);
                    }
                    JSONObject wrapper = new JSONObject();
                    wrapper.put("requestId", requestId);
                    wrapper.put("successCount", successCount);
                    wrapper.put("failCount", failCount);
                    wrapper.put("items", results);
                    pushEventToJs("onBatchResult", JSONObject.quote(wrapper.toString()));
                } catch (JSONException e) {
                    pushEventToJs("onBatchResult", "{\"requestId\":\"" + requestId + "\",\"successCount\":0,\"failCount\":1,\"items\":[]}");
                }
            });
        }

        @JavascriptInterface
        public void copyText(String label, String text) {
            mainHandler.post(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(label, text));
                    Toast.makeText(MainActivity.this, "Disalin ke clipboard", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void showToast(String message) {
            mainHandler.post(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show());
        }
    }
}
