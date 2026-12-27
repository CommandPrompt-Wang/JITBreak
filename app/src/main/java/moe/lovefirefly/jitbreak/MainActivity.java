package moe.lovefirefly.jitbreak;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private static final String[] MANAGER_PACKAGES = {
            "com.sukisu.nova",
            "com.sukisu.ultra",
            "me.weishu.kernelsu",
            "com.rifsxd.ksunext",
            "com.mksu",
            "com.ksu",
            "com.kernelsu",
            "com.sukisu"
    };

    private TextView logView;
    private TextView statusView;
    private Button rootButton;
    private boolean autoExploitPending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        window.setStatusBarColor(Color.parseColor("#0E1116"));
        window.setNavigationBarColor(Color.parseColor("#0E1116"));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.parseColor("#0E1116"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("JITBreak", 30, Color.parseColor("#F0F6FC"), true);
        root.addView(title, matchWrap());

        TextView subtitle = text("Huawei Nova 5 · SEA-AL00 · CVE-2023-6241", 12,
                Color.parseColor("#8B949E"), false);
        LinearLayout.LayoutParams subtitleLp = matchWrap();
        subtitleLp.topMargin = dp(4);
        root.addView(subtitle, subtitleLp);

        LinearLayout deviceCard = card();
        LinearLayout.LayoutParams deviceLp = matchWrap();
        deviceLp.topMargin = dp(20);
        root.addView(deviceCard, deviceLp);

        deviceCard.addView(text("设备", 13, Color.parseColor("#8B949E"), true));
        TextView deviceInfo = text(deviceInfo(), 14, Color.parseColor("#C9D1D9"), false);
        LinearLayout.LayoutParams deviceInfoLp = matchWrap();
        deviceInfoLp.topMargin = dp(8);
        deviceCard.addView(deviceInfo, deviceInfoLp);

        LinearLayout statusCard = card();
        LinearLayout.LayoutParams statusLp = matchWrap();
        statusLp.topMargin = dp(12);
        root.addView(statusCard, statusLp);

        statusCard.addView(text("Profile", 13, Color.parseColor("#8B949E"), true));
        Spinner profileSpinner = new Spinner(this);
        String[] profiles = { "SEA-AL00 / Kirin 810 / 4.14.116" };
        ArrayAdapter<String> profileAdapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, profiles) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setTextColor(Color.parseColor("#C9D1D9"));
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return view;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getDropDownView(position, convertView, parent);
                view.setTextColor(Color.parseColor("#C9D1D9"));
                view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return view;
            }
        };
        profileAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        profileSpinner.setAdapter(profileAdapter);
        profileSpinner.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                showProfileDialog();
            }
            return true;
        });
        LinearLayout.LayoutParams profileLp = matchWrap();
        profileLp.topMargin = dp(8);
        statusCard.addView(profileSpinner, profileLp);

        statusView = text("准备就绪", 13, Color.parseColor("#D2A8FF"), true);
        LinearLayout.LayoutParams statusViewLp = matchWrap();
        statusViewLp.topMargin = dp(12);
        statusCard.addView(statusView, statusViewLp);

        rootButton = new Button(this);
        rootButton.setText("一键提权");
        rootButton.setAllCaps(false);
        rootButton.setTextColor(Color.WHITE);
        rootButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        rootButton.setTypeface(Typeface.DEFAULT_BOLD);
        rootButton.setBackground(buttonBackground("#2F7CF6"));
        rootButton.setOnClickListener(v -> runExploit());
        LinearLayout.LayoutParams rootLp = matchWrap();
        rootLp.topMargin = dp(18);
        root.addView(rootButton, rootLp);

        LinearLayout logCard = card();
        LinearLayout.LayoutParams logLp = matchWrap();
        logLp.topMargin = dp(18);
        root.addView(logCard, logLp);

        logCard.addView(text("日志", 13, Color.parseColor("#8B949E"), true));
        logView = text("等待操作…", 12, Color.parseColor("#C9D1D9"), false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setLineSpacing(0f, 1.25f);
        logView.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        LinearLayout.LayoutParams logViewLp = matchWrap();
        logViewLp.topMargin = dp(8);
        logCard.addView(logView, logViewLp);

        setContentView(scroll);
        autoExploitPending = getIntent().getBooleanExtra("auto_exploit", false);
        showNoManagerIfRequested(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        showNoManagerIfRequested(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (autoExploitPending) {
            autoExploitPending = false;
            rootButton.post(this::runExploit);
        }
    }

    private void showNoManagerIfRequested(Intent intent) {
        if (intent != null && intent.getBooleanExtra("no_manager", false)) {
            intent.removeExtra("no_manager");
            showNoManagerDialog();
        }
    }

    private String deviceInfo() {
        String kernel = System.getProperty("os.version");
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS[0] : "unknown";
        return "型号：" + Build.MANUFACTURER + " " + Build.MODEL
                + "\n版本：" + Build.DISPLAY
                + "\nAndroid：" + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\n内核：" + kernel
                + "\nABI：" + abi
                + "\nUID：" + Process.myUid()
                + "\n包名：" + getPackageName();
    }

    private void runExploit() {
        if (NativeProbe.isKernelSuLoaded()) {
            statusView.setText("kernelsu 已加载");
            rootButton.postDelayed(this::launchManagerOrDialog, 3000L);
            return;
        }

        statusView.setText("提权中…");
        logView.setText("准备 exploit…");
        rootButton.setEnabled(false);

        File log = new File(getFilesDir(), "exploit.log");
        if (log.exists()) {
            //noinspection ResultOfMethodCallIgnored
            log.delete();
        }
        startForegroundService(new Intent(this, ExploitService.class));

        new Thread(() -> {
            try {
                String last = "";
                long deadline = System.currentTimeMillis() + 1_140_000L;
                while (System.currentTimeMillis() < deadline) {
                    String text = readFile(log);
                    if (!text.equals(last)) {
                        last = text;
                        final String shown = text;
                        runOnUiThread(() -> logView.setText(shown));
                    }
                    if (text.contains("ROOT SHIELD-FREE OK") || text.contains("ksud installed")) {
                        runOnUiThread(() -> {
                            statusView.setText("内核模块已加载");
                            rootButton.setEnabled(true);
                        });
                        return;
                    }
                    Thread.sleep(1000L);
                }
                finishExploit("exploit timed out", false);
            } catch (Throwable t) {
                finishExploit("error: " + t, true);
            }
        }, "jitbreak-poll").start();
    }

    private void finishExploit(String msg, boolean error) {
        final String message = msg;
        runOnUiThread(() -> {
            statusView.setText(message);
            logView.append("\n" + message + "\n");
            rootButton.setEnabled(true);
            if (error) {
                new AlertDialog.Builder(this)
                        .setTitle("提权失败")
                        .setMessage(message)
                        .setPositiveButton("确定", null)
                        .show();
            }
        });
    }

    private void launchManagerOrDialog() {
        PackageManager pm = getPackageManager();
        for (String pkg : MANAGER_PACKAGES) {
            Intent intent = pm.getLaunchIntentForPackage(pkg);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return;
            }
        }
        showNoManagerDialog();
    }

    private void showNoManagerDialog() {
        new AlertDialog.Builder(this)
                .setTitle("未找到管理器")
                .setMessage("内核模块已加载，但没有找到已安装的 KernelSU / SukiSU 管理器。请手动安装管理器后再打开。")
                .setPositiveButton("确定", null)
                .show();
    }

    private void showProfileDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Profile")
                .setMessage("当前仅针对华为 nova 5（SEA-AL00，Kirin 810，HarmonyOS 2.0.291，内核 4.14.116）完成硬编码，欢迎完成多设备适配，让旧机型重获新生。")
                .setPositiveButton("确定", null)
                .show();
    }

    private static String readFile(File file) {
        if (!file.exists()) {
            return "";
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int n = in.read(data);
            if (n <= 0) {
                return "";
            }
            return new String(data, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#151A21"));
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.parseColor("#2A313B"));
        card.setBackground(bg);
        card.setElevation(dp(2));
        return card;
    }

    private GradientDrawable buttonBackground(String color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(color));
        bg.setCornerRadius(dp(12));
        return bg;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        view.setLineSpacing(0f, 1.15f);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
