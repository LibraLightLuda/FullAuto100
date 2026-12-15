package dev.fullauto.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Roster {
    final List<JSONObject> records=new ArrayList<>();
    final int unranked;
    final String updated;
    final int missing;
    private final JSONObject source;
    private static final java.util.concurrent.ExecutorService pictures=Executors.newFixedThreadPool(2);

    Roster(String raw) throws JSONException {
        source=new JSONObject(raw);
        // v1.4.0 allowed an arbitrary public profile. It cannot establish account ownership.
        if (source.optBoolean("manual")) throw new JSONException("Account refresh required");
        updated=Instant.ofEpochMilli(source.getLong("at")).atZone(ZoneId.of("Asia/Seoul"))
            .format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm",Locale.KOREA));
        JSONArray rows=source.getJSONArray("records");
        int incomplete=0, unknown=0;
        Set<String> names=new HashSet<>();
        for (int i=0;i<rows.length();i++) {
            JSONObject c=rows.getJSONObject(i);
            String name=c.getString("name");
            if (!name.matches("[가-힣a-zA-Z0-9]{1,24}") || !names.add(name)) throw new JSONException("Invalid roster");
            if (c.optBoolean("missing")) incomplete++;
            else {
                c.getString("gear");
                c.getJSONArray("rows");
            }
            if (power(c)<0) unknown++;
            records.add(c);
        }
        if (records.size()==incomplete) throw new JSONException("No available character");
        records.sort(Comparator.comparingDouble(Roster::power).reversed()
            .thenComparing(Comparator.comparingDouble((JSONObject c)->number(c.optString("gear"))).reversed())
            .thenComparing(c->c.optString("name")));
        unranked=unknown;
        source.put("records",new JSONArray(records));
        missing=incomplete;
    }
    private static double number(String value) {
        String numeric=value.replace(",","").trim();
        if (!numeric.matches("[0-9]+(?:\\.[0-9]+)?")) return -1;
        double parsed=Double.parseDouble(numeric);
        return Double.isFinite(parsed)?parsed:-1;
    }
    static double power(JSONObject character) {
        return character.optBoolean("missing")?-1:number(character.optString("power"));
    }
    String json() { return source.toString(); }
    String main() { return records.get(0).optString("name"); }

    private static File imageFile(Context context,String address) throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(address.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String name=android.util.Base64.encodeToString(digest,android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE);
        return new File(context.getCacheDir(),"armory-"+name);
    }
    static Bitmap portrait(Context context,String address) {
        if (!address.matches("https://cdn-lostark\\.game\\.onstove\\.com/armory/[A-Za-z0-9/_.-]+(?:\\?v=\\d+)?")) return null;
        try {
            File file=imageFile(context,address);
            if (file.exists()) {
                Bitmap existing=BitmapFactory.decodeFile(file.getPath());
                if (existing!=null) return existing;
            }
            HttpsURLConnection connection=(HttpsURLConnection)new URL(address).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(7000);
            connection.setInstanceFollowRedirects(false);
            try {
                if (connection.getResponseCode()!=200) return null;
                try (InputStream stream=connection.getInputStream();
                     ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
                    byte[] buffer=new byte[8192];
                    for (int n;(n=stream.read(buffer))!=-1;) {
                        if (bytes.size()+n>3*1024*1024) return null;
                        bytes.write(buffer,0,n);
                    }
                    byte[] image=bytes.toByteArray();
                    BitmapFactory.Options opts=new BitmapFactory.Options();
                    opts.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(image,0,image.length,opts);
                    if (opts.outWidth<1 || opts.outHeight<1 || opts.outWidth>2400 || opts.outHeight>3000) return null;
                    opts.inJustDecodeBounds=false;
                    opts.inSampleSize=1;
                    while (opts.outWidth/opts.inSampleSize>850) opts.inSampleSize*=2;
                    Bitmap result=BitmapFactory.decodeByteArray(image,0,image.length,opts);
                    if (result!=null) try (FileOutputStream output=new FileOutputStream(file)) {
                        result.compress(Bitmap.CompressFormat.JPEG,92,output);
                    }
                    return result;
                }
            } finally { connection.disconnect(); }
        } catch (Exception unavailable) { return null; }
    }
    static void display(ImageView image,JSONObject character) {
        String url=character.optString("portrait");
        if (url.isEmpty()) return;
        Context app=image.getContext().getApplicationContext();
        pictures.execute(()->{
            Bitmap portrait=portrait(app,url);
            if (portrait!=null) new android.os.Handler(android.os.Looper.getMainLooper()).post(()->image.setImageBitmap(portrait));
        });
    }
}
