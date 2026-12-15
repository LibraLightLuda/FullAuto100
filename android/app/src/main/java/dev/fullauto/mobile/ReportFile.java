package dev.fullauto.mobile;

import android.content.*;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class ReportFile {
    private static File folder(Context context) { return new File(context.getCacheDir(),"reports"); }
    static Intent share(Context context,String report) throws IOException {
        File dir=folder(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
        File file=File.createTempFile("FullAuto100-", ".txt",dir);
        try (OutputStream out=new FileOutputStream(file)) {
            out.write(report.getBytes(StandardCharsets.UTF_8));
        }
        Uri uri=FileProvider.getUriForFile(context,context.getPackageName()+".reports",file);
        Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM,uri);
        intent.setClipData(ClipData.newRawUri("전체 기록",uri));
        return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    static void purge(Context context,boolean all) {
        File[] files=folder(context).listFiles();
        if (files==null) return;
        long expired=System.currentTimeMillis()-86400000L;
        for (File f:files) if (all || f.lastModified()<expired) f.delete();
    }
}
