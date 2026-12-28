package org.violinmate;

import static org.violinmate.Lang.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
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
            throw new IllegalArgumentException(tr("版本号格式不正确", "Unexpected version"));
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
            throw new IOException(tr("不是正式版本", "Not stable"));
        }
        String tag = release.getString("tag_name");
        String info = tr("当前版本：", "Installed: ") + current + tr("\n最新正式版：", "\nLatest release: ") + tag;
        if (!newer(tag, current)) return new Result(tr("暂无更新", "Up to date"), info, null, null);
        String notes = release.optString("body", "").trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        String apk = RELEASES + "/download/" + tag + "/ViolinMate.apk";
        JSONArray assets = release.optJSONArray("assets");
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (apk.equals(asset.optString("browser_download_url")) &&
                    "uploaded".equals(asset.optString("state"))) {
                return new Result(tr("发现新版本", "Update available"), info + "\n\n" + notes, apk, tr("下载 APK", "Download APK"));
            }
        }
        return new Result(tr("发现新版本", "Update available"), info + tr("\n\n暂未找到安装包，请查看发布页。", "\n\nNo APK was found. Check the release page."),
                RELEASES + "/tag/" + tag, tr("查看发布页", "View release"));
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
                return new Result(tr("检查更新受限", "Update check limited"), tr("GitHub 暂时限制访问，请稍后重试。", "GitHub is limiting requests. Try again later."), RELEASES, tr("查看发布页", "View release"));
            }
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (data.size() + n > 1024 * 1024) throw new IOException(tr("更新信息过大", "Response too large"));
                    data.write(buf, 0, n);
                }
                return parse(new JSONObject(data.toString("UTF-8")), current);
            }
        } finally {
            c.disconnect();
        }
    }

    static void check(Activity activity) {
        Toast.makeText(activity,tr("正在检查更新…", "Checking for updates…"),Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Result result;
            try {
                String current = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
                result = fetch(current);
            } catch (Exception ex) {
                result = new Result(tr("暂时无法检查更新", "Cannot check for updates"), tr("请检查网络或稍后重试，离线练琴不受影响。", "Check your connection or try again later. You can still practice offline."), RELEASES, tr("查看发布页", "View release"));
            }
            Result r = result;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                        .setTitle(r.title).setMessage(r.message).setNegativeButton(tr("关闭", "Close"), null);
                if (r.link != null) dialog.setPositiveButton(r.action, (d, i) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.link)));
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(activity, tr("没有可打开链接的浏览器", "No browser can open this link."), Toast.LENGTH_LONG).show();
                    }
                });
                dialog.show();
            });
        }, "ViolinMate-updates").start();
    }
}
