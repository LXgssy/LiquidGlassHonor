package io.github.liuran001.mmliquidglass;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

final class ReleaseCheck {
    private static final String REPOSITORY = SettingsActivity.REPOSITORY;
    static final String PAGE = "https://github.com/" + REPOSITORY + "/releases/latest";
    private static final String API = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private static final String QUARK_SHARE_ID = SettingsActivity.UPDATE_DOWNLOAD_URL.substring(
            SettingsActivity.UPDATE_DOWNLOAD_URL.lastIndexOf('/') + 1);
    private static final String QUARK_TOKEN = "https://drive-h.quark.cn/1/clouddrive/share/sharepage/token?pr=ucpro&fr=pc&uc_param_str=";
    private static final String QUARK_DETAIL = "https://drive-h.quark.cn/1/clouddrive/share/sharepage/detail?";
    private static final String QUARK_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final Pattern APK_VERSION = Pattern.compile("(?i)LiquidGlassHonor[-_ ]?v?([0-9]+\\.[0-9]+\\.[0-9]+)\\.apk");
    private static final Executor WORKER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // Only accessed on the main thread, shared by the two activities.
    static boolean checking;
    static boolean manualPending;

    private ReleaseCheck() {}

    private static SharedPreferences cache(Context app) {
        return app.getSharedPreferences("releases", Context.MODE_PRIVATE);
    }

    static String available(Context context) {
        SharedPreferences prefs = cache(context);
        String tag = prefs.getString("tag", "");
        int remoteCode = prefs.getInt("code", -1);
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long installedCode = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            if (remoteCode > 0) return remoteCode > installedCode ? tag : null;
            return ReleaseVersion.newer(tag, info.versionName) ? tag : null;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static void check(Context context, boolean manual) {
        Context app = context.getApplicationContext();
        if (checking) {
            manualPending |= manual;
            SettingsActivity.updateRelease(null, false);
            return;
        }
        long now = System.currentTimeMillis();
        long age = now - cache(app).getLong("attempt", 0);
        if (!manual && age >= 0 && age < 6 * 60 * 60 * 1000L) {
            SettingsActivity.updateRelease(null, false);
            return;
        }
        checking = true;
        manualPending = manual;
        cache(app).edit().putLong("attempt", now).apply();
        SettingsActivity.updateRelease(null, false);
        WORKER.execute(() -> {
            String error = null;
            try {
                RemoteRelease quark = null;
                Exception quarkError = null;
                try {
                    quark = fetchQuark();
                } catch (Exception e) {
                    quarkError = e;
                }
                if (quark != null) {
                    cache(app).edit()
                            .putString("tag", quark.tag)
                            .putInt("code", quark.versionCode)
                            .apply();
                } else {
                    String githubTag = null;
                    Exception githubError = null;
                    try {
                        githubTag = fetchGitHub();
                    } catch (Exception e) {
                        githubError = e;
                    }
                    if (githubTag != null) {
                        cache(app).edit()
                                .putString("tag", githubTag)
                                .putInt("code", -1)
                                .apply();
                    } else {
                        error = quarkError != null
                                ? "未能读取夸克网盘，GitHub 备用检查也失败，请检查网络后重试。"
                                : "未在夸克网盘找到可用安装包，GitHub 备用检查也失败，请检查网络后重试。";
                        if (githubError != null && githubError.getMessage() != null && !githubError.getMessage().isEmpty()) {
                            LiquidGlassModule.log(4, "Release check fallback failed: " + githubError.getMessage());
                        }
                    }
                }
            } catch (Exception e) {
                error = "未能检查更新，请检查网络后重试。";
            }
            String result = error;
            MAIN.post(() -> {
                checking = false;
                SettingsActivity.updateRelease(result, manualPending);
            });
        });
    }

    // A fixed, anonymous GET. No diagnostics, device data or credentials are attached.
    private static String fetchGitHub() throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(API).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(8000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "LiquidGlass-Android");
        try {
            int status = connection.getResponseCode();
            if (status == 404) throw new IOException("未找到公开正式版。若仓库为私有，请登录 GitHub 后查看。");
            if (status == 403 || status == 429) throw new IOException("GitHub 暂时限制了请求，请稍后重试。");
            if (status != 200) throw new IOException("GitHub 暂时不可用（HTTP " + status + "）。");
            try (InputStream stream = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int count;
                while ((count = stream.read(buf)) != -1) {
                    if (bytes.size() + count > 512 * 1024) throw new IOException("Release metadata too large");
                    bytes.write(buf, 0, count);
                }
                JSONObject json = new JSONObject(bytes.toString("UTF-8"));
                String tag = json.optString("tag_name");
                if (json.optBoolean("draft") || json.optBoolean("prerelease") || !ReleaseVersion.valid(tag))
                    throw new IOException("无法识别 GitHub 正式版标签。");
                return tag;
            }
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Reads the APK metadata exposed by the anonymous Quark share listing. The filename
     * fallback keeps the check working if Quark has not indexed the APK metadata yet.
     */
    private static RemoteRelease fetchQuark() throws Exception {
        JSONObject tokenBody = new JSONObject()
                .put("pwd_id", QUARK_SHARE_ID)
                .put("passcode", "");
        JSONObject tokenJson = requestQuarkJson(QUARK_TOKEN, "POST", tokenBody.toString());
        if (tokenJson.optInt("code", -1) != 0) throw new IOException("Quark token error");
        JSONObject tokenData = tokenJson.optJSONObject("data");
        String stoken = tokenData != null ? tokenData.optString("stoken", "") : "";
        if (stoken.isEmpty()) throw new IOException("Quark stoken missing");

        ArrayDeque<String> fids = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        fids.add("0");
        depths.add(0);
        RemoteRelease best = null;
        int scanned = 0;
        while (!fids.isEmpty() && scanned < 12) {
            String fid = fids.removeFirst();
            int depth = depths.removeFirst();
            scanned++;
            JSONObject detail = requestQuarkJson(detailUrl(fid, stoken), "GET", null);
            if (detail.optInt("code", -1) != 0) continue;
            JSONObject data = detail.optJSONObject("data");
            JSONArray list = data != null ? data.optJSONArray("list") : null;
            if (list == null) continue;
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item == null) continue;
                if (item.optBoolean("dir", false)) {
                    String child = item.optString("fid", "");
                    if (depth < 3 && !child.isEmpty()) {
                        fids.add(child);
                        depths.add(depth + 1);
                    }
                    continue;
                }
                RemoteRelease candidate = parseQuarkApk(item);
                if (candidate != null && (best == null || candidate.isNewerThan(best))) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    private static String detailUrl(String fid, String stoken) throws Exception {
        return QUARK_DETAIL
                + "pr=ucpro&fr=pc"
                + "&pwd_id=" + URLEncoder.encode(QUARK_SHARE_ID, "UTF-8")
                + "&stoken=" + URLEncoder.encode(stoken, "UTF-8")
                + "&pdir_fid=" + URLEncoder.encode(fid, "UTF-8")
                + "&force=0&page=1&size=50"
                + "&_fetch_banner=1&_fetch_share=1&_fetch_total=1"
                + "&_sort=" + URLEncoder.encode("file_type:asc,updated_at:desc", "UTF-8")
                + "&uc_param_str=";
    }

    private static JSONObject requestQuarkJson(String url, String method, String body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(8000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", QUARK_UA);
        connection.setRequestProperty("Referer", "https://pan.quark.cn/");
        connection.setRequestProperty("Origin", "https://pan.quark.cn");
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
        }
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("Quark HTTP " + status);
            try (InputStream stream = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int count;
                while ((count = stream.read(buf)) != -1) {
                    if (bytes.size() + count > 1024 * 1024) throw new IOException("Quark listing too large");
                    bytes.write(buf, 0, count);
                }
                return new JSONObject(bytes.toString("UTF-8"));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static RemoteRelease parseQuarkApk(JSONObject item) {
        String name = item.optString("file_name", "");
        if (!name.toLowerCase(Locale.US).endsWith(".apk")) return null;
        JSONObject info = item.optJSONObject("apk_info");
        String pkg = info != null ? info.optString("package_name", "") : "";
        String versionName = info != null ? info.optString("version_name", "") : "";
        int versionCode = info != null ? parsePositiveInt(info.optString("version_code", "")) : -1;

        if (!pkg.isEmpty()) {
            if (!BuildConfig.APPLICATION_ID.equals(pkg)) return null;
        } else if (!name.toLowerCase(Locale.US).contains("liquidglasshonor")) {
            return null;
        }
        if (!ReleaseVersion.valid(versionName)) {
            Matcher matcher = APK_VERSION.matcher(name);
            if (!matcher.matches()) return null;
            versionName = matcher.group(1);
        }
        if (!ReleaseVersion.valid(versionName)) return null;
        String tag = versionName.startsWith("v") || versionName.startsWith("V")
                ? "v" + versionName.substring(1)
                : "v" + versionName;
        return new RemoteRelease(tag, versionCode);
    }

    private static int parsePositiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static final class RemoteRelease {
        final String tag;
        final int versionCode;

        RemoteRelease(String tag, int versionCode) {
            this.tag = tag;
            this.versionCode = versionCode;
        }

        boolean isNewerThan(RemoteRelease other) {
            if (versionCode > 0 && other.versionCode > 0 && versionCode != other.versionCode) {
                return versionCode > other.versionCode;
            }
            return ReleaseVersion.newer(tag, other.tag);
        }
    }
}
