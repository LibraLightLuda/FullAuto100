package dev.fullauto.mobile;

import android.content.Context;
import android.content.pm.*;
import java.io.*;
import java.net.URL;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.IntConsumer;

final class UpdateApk {
    private UpdateApk() {}

    static File prepare(Context context,Releases.Update update,IntConsumer progress)
            throws IOException,PackageManager.NameNotFoundException {
        if (!update.downloadable() || !Releases.newer(update.version(),BuildConfig.VERSION_NAME)) {
            throw new IOException("Invalid update");
        }
        File dir=new File(context.getCacheDir(),"updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Update directory unavailable");
        File apk=new File(dir,"FullAuto100-Android-v"+update.version()+".apk");
        File temp=File.createTempFile("download-",".apk",dir);
        try {
            download(update,temp,progress);
            verifyPackage(context,temp,update.version());
            Files.move(temp.toPath(),apk.toPath(),StandardCopyOption.REPLACE_EXISTING);
            File[] files=dir.listFiles();
            if (files!=null) for (File file:files) {
                if (!file.equals(apk) && file.getName().startsWith("FullAuto100-Android-v")) file.delete();
            }
            return apk;
        } finally { temp.delete(); }
    }

    static void download(Releases.Update update,File file,IntConsumer progress) throws IOException {
        URL url=new URL(update.url());
        for (int redirects=0;redirects<=3;redirects++) {
            if (!allowed(url)) throw new IOException("Unexpected download origin");
            var connection=Releases.connect(url,16000);
            try {
                int code=connection.getResponseCode();
                if (code>=300 && code<400) {
                    String location=connection.getHeaderField("Location");
                    if (location==null) throw new IOException("Missing download location");
                    url=new URL(url,location);
                    continue;
                }
                if (code!=200) throw new IOException("APK unavailable");
                try (InputStream input=connection.getInputStream(); OutputStream output=new FileOutputStream(file)) {
                    checkedCopy(input,output,update,progress);
                    return;
                }
            } finally { connection.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    static boolean allowed(URL url) {
        return "https".equals(url.getProtocol()) && url.getUserInfo()==null
            && (url.getPort()==-1 || url.getPort()==443)
            && (("github.com".equals(url.getHost())
                 && url.getPath().startsWith("/LibraLightLuda/FullAuto100/releases/download/"))
                || "release-assets.githubusercontent.com".equals(url.getHost()));
    }

    static void checkedCopy(InputStream input,OutputStream output,Releases.Update release,IntConsumer progress)
            throws IOException {
        if (!release.downloadable()) throw new IOException("Missing APK verification metadata");
        MessageDigest digest;
        try { digest=MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        byte[] buffer=new byte[32768];
        long length=0;
        int previous=-1;
        for (int n;(n=input.read(buffer))!=-1;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            length+=n;
            if (length>release.size()) throw new IOException("APK larger than expected");
            digest.update(buffer,0,n);
            output.write(buffer,0,n);
            int percent=(int)(length*100/release.size());
            if (percent!=previous) {
                progress.accept(percent);
                previous=percent;
            }
        }
        StringBuilder hex=new StringBuilder("sha256:");
        for (byte b:digest.digest()) {
            hex.append(Character.forDigit((b&255)>>>4,16)).append(Character.forDigit(b&15,16));
        }
        if (length!=release.size() || !release.digest().contentEquals(hex)) {
            throw new IOException("APK checksum mismatch");
        }
    }

    private static void verifyPackage(Context context,File apk,String version)
            throws IOException,PackageManager.NameNotFoundException {
        PackageManager manager=context.getPackageManager();
        int flags=PackageManager.GET_SIGNING_CERTIFICATES;
        PackageInfo installed=manager.getPackageInfo(context.getPackageName(),flags);
        PackageInfo candidate=manager.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if (!compatible(installed,candidate,version)) throw new IOException("APK identity or signer mismatch");
    }

    static boolean compatible(PackageInfo installed,PackageInfo candidate,String version) {
        if (candidate==null || !installed.packageName.equals(candidate.packageName)
                || !version.equals(candidate.versionName) || candidate.getLongVersionCode()<=installed.getLongVersionCode()) {
            return false;
        }
        if (installed.signingInfo==null || candidate.signingInfo==null) return false;
        return sameSigners(installed.signingInfo.getApkContentsSigners(),candidate.signingInfo.getApkContentsSigners());
    }

    static boolean sameSigners(Signature[] current,Signature[] incoming) {
        return current!=null && incoming!=null && current.length>0 && current.length==incoming.length
            && new HashSet<>(Arrays.asList(current)).equals(new HashSet<>(Arrays.asList(incoming)));
    }
}
