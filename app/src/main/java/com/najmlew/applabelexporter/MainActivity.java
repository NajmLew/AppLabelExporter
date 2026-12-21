package com.najmlew.applabelexporter;

import android.app.Activity;
import android.content.ContentValues;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedWriter;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private TextView status;
    private Button exportButton;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        // ADB starts this activity; export immediately so the PC script can wait for the file.
        exportApps();
    }

    private void buildUi() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 48, 32, 32);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(this);
        title.setText("已安装应用名称导出");
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        status = new TextView(this);
        status.setText("正在读取应用列表…");
        status.setTextSize(16);
        status.setPadding(0, 28, 0, 28);
        layout.addView(status);

        exportButton = new Button(this);
        exportButton.setText("重新导出 CSV");
        exportButton.setOnClickListener(v -> exportApps());
        layout.addView(exportButton);

        setContentView(layout);
    }

    private void exportApps() {
        if (exportButton != null) exportButton.setEnabled(false);
        if (status != null) status.setText("正在读取应用列表…");
        new Thread(() -> {
            try {
                List<Row> rows = collectApps();
                String fileName = "AppList.csv";
                Uri uri = writeCsv(fileName, rows);
                runOnUiThread(() -> {
                    status.setText("导出成功！\n应用数量：" + rows.size()
                            + "\n文件：Download/" + fileName
                            + "\n\n电脑端可使用 ADB 拉取。");
                    exportButton.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("导出失败：\n" + e.getMessage());
                    exportButton.setEnabled(true);
                });
            }
        }).start();
    }

    private List<Row> collectApps() throws Exception {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> installed = pm.getInstalledApplications(0);
        List<Row> rows = new ArrayList<>();

        for (ApplicationInfo app : installed) {
            CharSequence label;
            try {
                // Uses the label resolved by Android for this device's current configuration/locale.
                label = pm.getApplicationLabel(app);
            } catch (Exception ignored) {
                label = app.packageName;
            }

            String name = label == null ? app.packageName : label.toString().trim();
            if (name.isEmpty()) name = app.packageName;

            boolean system = (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || (app.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;

            String versionName = "";
            long versionCode = 0;
            try {
                PackageInfo pi = pm.getPackageInfo(app.packageName, 0);
                versionName = pi.versionName == null ? "" : pi.versionName;
                if (Build.VERSION.SDK_INT >= 28) {
                    versionCode = pi.getLongVersionCode();
                } else {
                    // minSdk 26, retained for completeness.
                    versionCode = pi.versionCode;
                }
            } catch (PackageManager.NameNotFoundException ignored) { }

            rows.add(new Row(name, app.packageName, system ? "系统应用" : "用户应用",
                    versionName, String.valueOf(versionCode)));
        }

        Collections.sort(rows, Comparator.comparing((Row r) -> r.name,
                String.CASE_INSENSITIVE_ORDER).thenComparing(r -> r.packageName));
        return rows;
    }

    private Uri writeCsv(String displayName, List<Row> rows) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            // Replace the previous export in the public Downloads collection.
            getContentResolver().delete(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{displayName});

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri uri = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("无法在 Download 目录创建 CSV 文件");

            try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
                if (out == null) throw new IllegalStateException("无法打开 CSV 输出流");
                writeRows(out, rows);
            } catch (Exception e) {
                getContentResolver().delete(uri, null, null);
                throw e;
            }

            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(uri, done, null, null);
            return uri;
        } else {
            // Android 8/9 fallback: app-specific external files, accessible through adb pull.
            java.io.File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) throw new IllegalStateException("外部存储不可用");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("无法创建导出目录");
            java.io.File file = new java.io.File(dir, displayName);
            try (OutputStream out = new java.io.FileOutputStream(file)) {
                writeRows(out, rows);
            }
            return Uri.fromFile(file);
        }
    }

    private void writeRows(OutputStream out, List<Row> rows) throws Exception {
        // UTF-8 BOM helps Excel on Windows recognize Chinese text.
        out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
            writer.write("序号,应用名称,包名,应用类型,版本名称,版本号");
            writer.newLine();
            int index = 1;
            for (Row row : rows) {
                writer.write(index++ + "," + csv(row.name) + "," + csv(row.packageName)
                        + "," + csv(row.type) + "," + csv(row.versionName)
                        + "," + csv(row.versionCode));
                writer.newLine();
            }
            writer.flush();
        }
    }

    private String csv(String value) {
        if (value == null) value = "";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static class Row {
        final String name, packageName, type, versionName, versionCode;
        Row(String name, String packageName, String type, String versionName, String versionCode) {
            this.name = name;
            this.packageName = packageName;
            this.type = type;
            this.versionName = versionName;
            this.versionCode = versionCode;
        }
    }
}
