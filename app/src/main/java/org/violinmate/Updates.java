package org.violinmate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Button;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** User-initiated check only. Installation stays with the browser and Android. */
final class Updates {
    private static final String REPO = "cnwuzhh/ViolinMate";
    private static final String RELEASES = "https://github.com/" + REPO + "/releases";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";

    private static String[] parts(String version) {
        if (!version.matches("v?[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")) {
            throw new IllegalArgumentException("Unexpected version");
        }
        return version.replace("v", "").split("\\.");
    }

    static boolean newer(String tag, String installed) {
        String[] a = parts(tag), b = parts(installed);
        for (int i = 0; i < 3; i++) {
            int diff = Integer.parseInt(a[i]) - Integer.parseInt(b[i]);
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static final class Result {
        final String title, message, link, action;
        Result(String title, String message, String link, String action) {
            this.title = title;
            this.message = message;
            this.link = link;
            this.action = action;
        }
    }

    static Result parse(JSONObject release, String current) throws Exception {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) {
            throw new IOException("Not stable");
        }
        String tag = release.getString("tag_name");
        String info = "当前版本：" + current + "\n最新正式版：" + tag;
        if (!newer(tag, current)) return new Result("暂无更新", info, null, null);
        String notes = release.optString("body", "").trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        String apk = RELEASES + "/download/" + tag + "/ViolinMate.apk";
        JSONArray assets = release.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (apk.equals(asset.optString("browser_download_url")) &&
                    "uploaded".equals(asset.optString("state"))) {
                return new Result("发现新版本", info + "\n\n" + notes, apk, "下载 APK");
            }
        }
        return new Result("发现新版本", info + "\n\n暂未找到安装包，请查看发布页。",
                RELEASES + "/tag/" + tag, "查看发布页");
    }

    private static Result fetch(String current) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "ViolinMate-Android");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            int code = c.getResponseCode();
            if (code == 403 || code == 429) {
                return new Result("检查更新受限", "GitHub 暂时限制访问，请稍后重试。", RELEASES, "查看发布页");
            }
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (data.size() + n > 1024 * 1024) throw new IOException("Response too large");
                    data.write(buf, 0, n);
                }
                return parse(new JSONObject(data.toString("UTF-8")), current);
            }
        } finally {
            c.disconnect();
        }
    }

    static void check(Activity activity, Button button) {
        button.setEnabled(false);
        button.setText("检查中…");
        new Thread(() -> {
            Result result;
            try {
                String current = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
                result = fetch(current);
            } catch (Exception ex) {
                result = new Result("暂时无法检查更新", "请检查网络或稍后重试，离线练琴不受影响。", RELEASES, "查看发布页");
            }
            Result r = result;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                button.setText("检查更新");
                button.setEnabled(true);
                AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                        .setTitle(r.title).setMessage(r.message).setNegativeButton("关闭", null);
                if (r.link != null) dialog.setPositiveButton(r.action, (d, i) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.link)));
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(activity, "没有可打开链接的浏览器", Toast.LENGTH_LONG).show();
                    }
                });
                dialog.show();
            });
        }, "ViolinMate-updates").start();
    }
}
