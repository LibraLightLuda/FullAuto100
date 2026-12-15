package dev.fullauto.mobile;

import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.regex.*;

final class Releases {
    static final String BASE="https://github.com/LibraLightLuda/FullAuto100/releases";
    private static final Pattern APK=Pattern.compile("FullAuto100-Android-v(\\d{1,6}\\.\\d{1,6}\\.\\d{1,6})\\.apk");
    static boolean newer(String a,String b) {
        String[] x=a.split("\\."),y=b.split("\\.");
        for(int i=0;i<3;i++) {
            int diff=Integer.parseInt(x[i])-Integer.parseInt(y[i]);
            if(diff!=0) return diff>0;
        }
        return false;
    }
    static String latest(SharedPreferences prefs,boolean force) throws IOException,JSONException {
        long now=System.currentTimeMillis();
        if(!force && now-prefs.getLong("checked",0)<86400000) return prefs.getString("apk","");
        HttpURLConnection connection=(HttpURLConnection)new URL(
            "https://api.github.com/repos/LibraLightLuda/FullAuto100/releases?per_page=30").openConnection();
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(9000);
        connection.setInstanceFollowRedirects(false);
        try {
            if(connection.getResponseCode()!=200) throw new IOException();
            StringBuilder body=new StringBuilder();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),"UTF-8"))) {
                for(String line;(line=reader.readLine())!=null;) {
                    body.append(line);
                    if(body.length()>4000000) throw new IOException();
                }
            }
            JSONArray releases=new JSONArray(body.toString());
            String latest="";
            for(int i=0;i<releases.length();i++) {
                JSONObject release=releases.getJSONObject(i);
                if(release.optBoolean("draft")||release.optBoolean("prerelease")) continue;
                JSONArray assets=release.getJSONArray("assets");
                for(int k=0;k<assets.length();k++) {
                    JSONObject asset=assets.getJSONObject(k);
                    Matcher match=APK.matcher(asset.getString("name"));
                    if(!match.matches()) continue;
                    String version=match.group(1);
                    String expected=BASE+"/download/"+release.getString("tag_name")+"/"+match.group();
                    if(expected.equals(asset.getString("browser_download_url")) &&
                        (latest.isEmpty()||newer(version,latest))) latest=version;
                }
            }
            prefs.edit().putLong("checked",now).putString("apk",latest).apply();
            return latest;
        } finally {connection.disconnect();}
    }
}
