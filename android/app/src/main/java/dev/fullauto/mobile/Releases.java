package dev.fullauto.mobile;

import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

final class Releases {
    static final String BASE="https://github.com/LibraLightLuda/FullAuto100/releases";
    static final long MAX_APK=128L*1024*1024;
    private static final Pattern APK=Pattern.compile("FullAuto100-Android-v(\\d{1,6}\\.\\d{1,6}\\.\\d{1,6})\\.apk");

    record Update(String version,String url,String digest,long size) {
        String page() { return BASE+"/tag/android-v"+version; }
        boolean downloadable() { return digest.matches("sha256:[a-f0-9]{64}") && size>0 && size<=MAX_APK; }
    }

    static boolean newer(String a,String b) {
        String[] x=a.split("\\."), y=b.split("\\.");
        for (int i=0;i<3;i++) {
            int diff=Integer.parseInt(x[i])-Integer.parseInt(y[i]);
            if (diff!=0) return diff>0;
        }
        return false;
    }

    static Update select(JSONArray releases) {
        Update latest=null;
        for (int i=0;i<releases.length();i++) {
            JSONObject release=releases.optJSONObject(i);
            if (release==null || release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
            JSONArray assets=release.optJSONArray("assets");
            if (assets==null) continue;
            for (int k=0;k<assets.length();k++) {
                JSONObject asset=assets.optJSONObject(k);
                if (asset==null || !"uploaded".equals(asset.optString("state"))) continue;
                Matcher apk=APK.matcher(asset.optString("name"));
                if (!apk.matches()) continue;
                String version=apk.group(1), tag="android-v"+version;
                String url=BASE+"/download/"+tag+"/"+apk.group();
                if (!tag.equals(release.optString("tag_name")) || !url.equals(asset.optString("browser_download_url"))) continue;
                if (latest==null || newer(version,latest.version())) {
                    latest=new Update(version,url,asset.optString("digest",""),asset.optLong("size"));
                }
            }
        }
        return latest;
    }

    static Update cached(SharedPreferences prefs) throws JSONException {
        return select(new JSONArray(prefs.getString("verifiedRelease","[]")));
    }

    static Update latest(SharedPreferences prefs,boolean force) throws IOException,JSONException {
        HttpsURLConnection connection=connect(new URL(
            "https://api.github.com/repos/LibraLightLuda/FullAuto100/releases?per_page=30"),9000);
        connection.setRequestProperty("Accept","application/vnd.github+json");
        String etag=prefs.getString("releaseEtag","");
        if (!force && !etag.isEmpty()) connection.setRequestProperty("If-None-Match",etag);
        try {
            int status=connection.getResponseCode();
            if (status==304) return cached(prefs);
            if (status!=200) throw new IOException("GitHub release list unavailable");
            JSONArray releases=new JSONArray(read(connection.getInputStream(),4_000_000));
            Update update=select(releases);
            JSONArray cached=new JSONArray();
            if (update!=null) {
                cached.put(new JSONObject().put("tag_name","android-v"+update.version())
                    .put("assets",new JSONArray().put(new JSONObject()
                        .put("state","uploaded").put("name","FullAuto100-Android-v"+update.version()+".apk")
                        .put("browser_download_url",update.url()).put("digest",update.digest()).put("size",update.size()))));
            }
            prefs.edit().putString("releaseEtag",connection.getHeaderField("ETag"))
                .putString("verifiedRelease",cached.toString()).apply();
            return update;
        } finally { connection.disconnect(); }
    }

    static HttpsURLConnection connect(URL url,int timeout) throws IOException {
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
        connection.setConnectTimeout(timeout);
        connection.setReadTimeout(timeout);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent","FullAuto100-Android/"+BuildConfig.VERSION_NAME);
        return connection;
    }

    private static String read(InputStream input,int limit) throws IOException {
        try (InputStream stream=input; ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];
            for (int count;(count=stream.read(buffer))!=-1;) {
                if (bytes.size()+count>limit) throw new IOException("GitHub response too large");
                bytes.write(buffer,0,count);
            }
            return bytes.toString(StandardCharsets.UTF_8.name());
        }
    }
}
