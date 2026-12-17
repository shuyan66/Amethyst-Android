package net.kdt.pojavlaunch.automod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * One-click mod importer using only the official Modrinth API v2.
 * Flow: search (downloads) -> best matching project -> latest compatible version -> download jar -> verify sha1/sha512.
 */
public final class ModrinthAutoImporter {
    public static final String API_BASE = "https://api.modrinth.com/v2";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final String USER_AGENT = "MCDesktopLauncher/1.1.7 (Android; Modrinth auto import)";

    public interface LogListener {
        void onLog(String line);
    }

    public static final class Result {
        public boolean success;
        public boolean skipped;
        public String projectTitle = "";
        public String projectId = "";
        public String versionNumber = "";
        public String fileName = "";
        public String savedPath = "";
        public String error = "";
        public String log = "";
    }

    private ModrinthAutoImporter() {}

    public Result importMod(String keywordInput, String gameVersionInput, String loaderInput,
                            boolean overwrite, File modsDir, LogListener listener) {
        Result result = new Result();
        StringBuilder log = new StringBuilder();
        String keyword = safeTrim(keywordInput);
        String gameVersion = safeTrim(gameVersionInput);
        String loader = safeTrim(loaderInput).toLowerCase(Locale.US);

        append(listener, log, "搜索关键词：" + keyword);
        append(listener, log, "游戏版本：" + gameVersion + "；加载器：" + loader);

        if (keyword.isEmpty() || gameVersion.isEmpty() || loader.isEmpty()) {
            return fail(result, log, "输入不完整：需要模组名称关键词、游戏版本和加载器（fabric/forge/neoforge）。");
        }
        if (!loader.equals("fabric") && !loader.equals("forge") && !loader.equals("neoforge")) {
            return fail(result, log, "不支持的加载器：" + loader + "（仅支持 fabric / forge / neoforge）。");
        }
        if (modsDir == null) {
            return fail(result, log, "磁盘写入失败：无法获取 mods 目录。");
        }
        if (!modsDir.exists() && !modsDir.mkdirs()) {
            return fail(result, log, "磁盘写入失败：无法创建目录 " + modsDir.getAbsolutePath());
        }
        if (!modsDir.isDirectory() || !modsDir.canWrite()) {
            return fail(result, log, "磁盘写入失败：mods 目录不可写 " + modsDir.getAbsolutePath());
        }

        try {
            // 1. Search mods, sorted by downloads, first match.
            JsonArray facets = new JsonArray();
            JsonArray facetType = new JsonArray();
            facetType.add("project_type:mod");
            facets.add(facetType);
            JsonArray facetVersion = new JsonArray();
            facetVersion.add("versions:" + gameVersion);
            facets.add(facetVersion);
            JsonArray facetLoader = new JsonArray();
            facetLoader.add("categories:" + loader);
            facets.add(facetLoader);

            String searchUrl = API_BASE + "/search?query=" + encode(keyword)
                    + "&facets=" + encode(facets.toString())
                    + "&index=downloads&limit=1&offset=0";
            JsonObject searchObj = getJsonObject(searchUrl);
            JsonArray hits = searchObj.getAsJsonArray("hits");
            if (hits == null || hits.size() == 0) {
                return fail(result, log, "无匹配结果：在 Modrinth 未找到关键词=<" + keyword + ">、版本=<"
                        + gameVersion + ">、加载器=<" + loader + "> 的模组。");
            }
            JsonObject hit = hits.get(0).getAsJsonObject();
            result.projectId = getString(hit, "project_id");
            result.projectTitle = getString(hit, "title");
            long downloads = hit.has("downloads") && !hit.get("downloads").isJsonNull()
                    ? hit.get("downloads").getAsLong() : -1;
            if (result.projectId.isEmpty()) {
                return fail(result, log, "搜索返回的数据缺少 project_id。");
            }
            append(listener, log, "命中模组：" + result.projectTitle + "（project_id=" + result.projectId
                    + (downloads >= 0 ? "，下载量=" + downloads : "") + "）");

            // 2. Compatible versions, newest first.
            JsonArray loaderArr = new JsonArray();
            loaderArr.add(loader);
            JsonArray gameVersionArr = new JsonArray();
            gameVersionArr.add(gameVersion);
            String versionsUrl = API_BASE + "/project/" + encode(result.projectId)
                    + "/version?loaders=" + encode(loaderArr.toString())
                    + "&game_versions=" + encode(gameVersionArr.toString());
            JsonElement versionsEl = getJson(versionsUrl);
            JsonArray versions;
            if (versionsEl != null && versionsEl.isJsonArray()) {
                versions = versionsEl.getAsJsonArray();
            } else {
                versions = new JsonArray();
            }

            JsonObject bestVersion = null;
            String bestDate = "";
            for (JsonElement el : versions) {
                if (!el.isJsonObject()) continue;
                JsonObject v = el.getAsJsonObject();
                if (!arrayContainsIgnoreCase(v.getAsJsonArray("loaders"), loader)) continue;
                if (!arrayContainsExact(v.getAsJsonArray("game_versions"), gameVersion)) continue;
                String date = getString(v, "date_published");
                if (bestVersion == null || date.compareTo(bestDate) > 0) {
                    bestVersion = v;
                    bestDate = date;
                }
            }
            if (bestVersion == null) {
                return fail(result, log, "版本不兼容：模组 <" + result.projectTitle + "> 没有适用于 Minecraft "
                        + gameVersion + " / " + loader + " 的版本。");
            }
            result.versionNumber = getString(bestVersion, "version_number");
            if (result.versionNumber.isEmpty()) result.versionNumber = getString(bestVersion, "name");
            append(listener, log, "版本号：" + result.versionNumber
                    + (bestDate.isEmpty() ? "" : "（发布日期 " + bestDate + "）"));

            // 3. Pick the primary .jar file.
            JsonArray files = bestVersion.getAsJsonArray("files");
            JsonObject chosenFile = null;
            if (files != null) {
                for (JsonElement el : files) {
                    if (!el.isJsonObject()) continue;
                    JsonObject f = el.getAsJsonObject();
                    String fn = getString(f, "filename");
                    if (!fn.toLowerCase(Locale.US).endsWith(".jar")) continue;
                    boolean primary = f.has("primary") && !f.get("primary").isJsonNull() && f.get("primary").getAsBoolean();
                    if (primary) { chosenFile = f; break; }
                    if (chosenFile == null) chosenFile = f;
                }
            }
            if (chosenFile == null) {
                return fail(result, log, "该版本没有可下载的 .jar 文件。");
            }
            String url = getString(chosenFile, "url");
            String filename = getString(chosenFile, "filename");
            if (url.isEmpty() || filename.isEmpty()) {
                return fail(result, log, "Modrinth 版本文件信息不完整（缺少 url 或 filename）。");
            }
            if (filename.contains("/") || filename.contains("\\") || filename.contains("..")) {
                return fail(result, log, "下载被拒绝：非法文件名 " + filename);
            }
            File finalFile = new File(modsDir, filename);
            String rootPath = modsDir.getCanonicalPath();
            if (!finalFile.getCanonicalPath().startsWith(rootPath + File.separator)) {
                return fail(result, log, "下载被拒绝：保存路径越界 " + finalFile.getAbsolutePath());
            }
            result.fileName = filename;
            result.savedPath = finalFile.getAbsolutePath();
            append(listener, log, "保存路径：" + result.savedPath);

            // 4. Existing file policy.
            if (finalFile.exists() && !overwrite) {
                result.success = true;
                result.skipped = true;
                append(listener, log, "同名文件已存在，已跳过下载（可在界面勾选覆盖同名文件）。");
                result.log = log.toString();
                return result;
            }
            if (finalFile.exists()) {
                append(listener, log, "同名文件已存在，将在校验通过后覆盖。");
            }

            // 5. Hashes from Modrinth API.
            JsonObject hashes = chosenFile.getAsJsonObject("hashes");
            String expectedSha1 = getString(hashes, "sha1");
            String expectedSha512 = getString(hashes, "sha512");
            if (expectedSha1.isEmpty() && expectedSha512.isEmpty()) {
                return fail(result, log, "Modrinth API 未返回哈希，无法校验文件完整性。");
            }

            append(listener, log, "开始下载：" + url);
            File tempFile = new File(modsDir, filename + ".part");
            try {
                downloadAndVerify(url, tempFile, expectedSha1, expectedSha512, listener, log);
                if (finalFile.exists() && !finalFile.delete()) {
                    throw new IOException("无法删除已存在的同名文件 " + finalFile.getAbsolutePath());
                }
                if (!tempFile.renameTo(finalFile)) {
                    copyFile(tempFile, finalFile);
                    if (!tempFile.delete()) tempFile.deleteOnExit();
                }
            } catch (IOException e) {
                if (tempFile.exists()) tempFile.delete();
                throw e;
            }

            result.success = true;
            result.savedPath = finalFile.getAbsolutePath();
            append(listener, log, "导入完成：" + finalFile.getAbsolutePath());
            result.log = log.toString();
            return result;
        } catch (SocketTimeoutException e) {
            return fail(result, log, "网络超时：连接 Modrinth API 超时，请检查网络后重试。");
        } catch (UnknownHostException e) {
            return fail(result, log, "网络错误：无法解析 api.modrinth.com，请检查网络连接。");
        } catch (IOException e) {
            return fail(result, log, "操作失败：" + e.getMessage());
        } catch (Exception e) {
            return fail(result, log, "导入失败：" + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private Result fail(Result result, StringBuilder log, String message) {
        result.success = false;
        result.error = message;
        append(null, log, "失败：" + message);
        result.log = log.toString();
        return result;
    }

    private static void append(LogListener listener, StringBuilder log, String line) {
        log.append(line).append('\n');
        if (listener != null) {
            try { listener.onLog(line); } catch (Throwable ignored) {}
        }
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return value;
        }
    }

    private JsonElement getJson(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("Modrinth API HTTP " + code + " (" + url + ")");
            }
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                String body = readAll(in);
                return new JsonParser().parse(body);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private JsonObject getJsonObject(String url) throws IOException {
        JsonElement el = getJson(url);
        if (el == null || !el.isJsonObject()) {
            throw new IOException("Modrinth API 返回了无法解析的 JSON。");
        }
        return el.getAsJsonObject();
    }

    private static String readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) != -1) bos.write(buf, 0, r);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void downloadAndVerify(String url, File tempFile, String expectedSha1, String expectedSha512,
                                   LogListener listener, StringBuilder log) throws IOException {
        HttpURLConnection conn = null;
        MessageDigest md1 = null;
        MessageDigest md512 = null;
        try {
            if (!expectedSha1.isEmpty()) md1 = MessageDigest.getInstance("SHA-1");
            if (!expectedSha512.isEmpty()) md512 = MessageDigest.getInstance("SHA-512");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("设备不支持所需哈希算法：" + e.getMessage());
        }
        long total = 0;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("下载失败：HTTP " + code);
            }
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(tempFile))) {
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) != -1) {
                    try {
                        out.write(buf, 0, r);
                    } catch (IOException e) {
                        throw new IOException("磁盘写入失败：" + e.getMessage(), e);
                    }
                    if (md1 != null) md1.update(buf, 0, r);
                    if (md512 != null) md512.update(buf, 0, r);
                    total += r;
                }
                try { out.flush(); } catch (IOException e) {
                    throw new IOException("磁盘写入失败：" + e.getMessage(), e);
                }
            }
        } catch (SocketTimeoutException e) {
            throw e;
        } catch (UnknownHostException e) {
            throw e;
        } catch (IOException e) {
            throw e;
        } finally {
            if (conn != null) conn.disconnect();
        }

        append(listener, log, "下载完成，大小：" + total + " 字节");
        verifyHash("SHA-1", expectedSha1, md1, tempFile);
        verifyHash("SHA-512", expectedSha512, md512, tempFile);
        append(listener, log, "哈希校验通过（" + (expectedSha512.isEmpty() ? "SHA-1" : "SHA-512") + "）。");
    }

    private void verifyHash(String algo, String expected, MessageDigest digest, File file) throws IOException {
        if (expected == null || expected.isEmpty() || digest == null) return;
        String actual = toHex(digest.digest());
        if (!expected.equalsIgnoreCase(actual)) {
            throw new IOException("哈希校验失败（" + algo + "）：期望 " + expected + "，实际 " + actual);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) != -1) {
                try { out.write(buf, 0, r); } catch (IOException e) {
                    throw new IOException("磁盘写入失败：" + e.getMessage(), e);
                }
            }
            out.flush();
        }
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
        try { return obj.get(key).getAsString(); } catch (Exception e) { return ""; }
    }

    private static boolean arrayContainsIgnoreCase(JsonArray arr, String value) {
        if (arr == null) return false;
        for (JsonElement el : arr) {
            if (!el.isJsonNull() && el.getAsString().equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private static boolean arrayContainsExact(JsonArray arr, String value) {
        if (arr == null) return false;
        for (JsonElement el : arr) {
            if (!el.isJsonNull() && el.getAsString().equals(value)) return true;
        }
        return false;
    }
}
