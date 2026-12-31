package dev.fullauto.mobile;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

final class UpdateFlow {
    private static final int INSTALL_PERMISSION=732;
    private final MainActivity activity;
    private final BooleanSupplier idle;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> download;
    private AlertDialog progressDialog;
    private AlertDialog updateDialog;
    private Releases.Update offer;
    private File prepared;
    private int attempt;
    private boolean checking,manual,closed,returningFromSettings;
    private boolean returningFromUpdate;

    UpdateFlow(MainActivity activity,BooleanSupplier idle) {
        this.activity=activity;
        this.idle=idle;
    }

    void onAppOpen() {
        if (returningFromUpdate || returningFromSettings || prepared!=null || download!=null ||
            (updateDialog!=null && updateDialog.isShowing())) {
            returningFromUpdate=false;
            return;
        }
        offer=null;
        check(false);
    }

    void check(boolean manualCheck) {
        if (closed || download!=null) return;
        manual|=manualCheck;
        if (checking) return;
        checking=true;
        if (manualCheck) activity.toast("최신 Android 버전을 확인합니다.");
        var preferences=activity.getSharedPreferences("release",Context.MODE_PRIVATE);
        worker.execute(()->{
            try {
                Releases.Update latest=Releases.latest(preferences,manualCheck);
                activity.runOnUiThread(()->{
                    if (closed) return;
                    checking=false;
                    showResult(latest);
                    manual=false;
                });
            } catch (Exception failure) {
                activity.runOnUiThread(()->{
                    if (closed) return;
                    checking=false;
                    if (manual && ready()) activity.toast("업데이트 확인에 실패했습니다. 연결 상태를 확인하세요.");
                    manual=false;
                });
            }
        });
    }

    void showResult(Releases.Update latest) {
        if (closed || (updateDialog!=null && updateDialog.isShowing())) return;
        if (latest!=null && Releases.newer(latest.version(),BuildConfig.VERSION_NAME)) {
            offer=latest;
            onFocus();
        } else if (manual && ready()) {
            activity.toast(latest==null?"공개 Android 릴리즈를 찾지 못했습니다.":"최신 버전을 사용 중입니다.");
        }
    }

    void onFocus() {
        if (!ready()) return;
        if (prepared!=null) {
            if (returningFromSettings) return;
            installPrepared();
            return;
        }
        if (offer==null || download!=null) return;
        Releases.Update update=offer;
        offer=null;
        LinearLayout body=activity.column(16);
        body.addView(activity.label("현재 버전 "+BuildConfig.VERSION_NAME+"\n새 버전을 내려받아 설치할 수 있습니다.",MainActivity.BODY_SP,MainActivity.SUB,false));
        if (update.downloadable()) {
            activity.gap(body,12);
            body.addView(activity.button("변경사항",MainActivity.PALE,MainActivity.TEAL,()->{
                updateDialog.dismiss();
                openRelease(update);
            }));
        }
        AlertDialog.Builder dialog=activity.sheet("새 버전 "+update.version(),body)
            .setNegativeButton("나중에",null);
        if (update.downloadable()) dialog.setPositiveButton("다운로드 및 설치",(d,i)->download(update));
        else dialog.setPositiveButton("GitHub에서 열기",(d,i)->openRelease(update));
        updateDialog=activity.present(dialog);
        updateDialog.setOnDismissListener(d->updateDialog=null);
    }

    private boolean ready() {
        return !closed && !activity.isFinishing() && activity.hasWindowFocus() && idle.getAsBoolean();
    }

    private void openRelease(Releases.Update update) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(update.page())));
            returningFromUpdate=true;
        }
        catch (ActivityNotFoundException e) { activity.toast("브라우저를 열 수 없습니다."); }
    }

    private void download(Releases.Update update) {
        LinearLayout body=activity.column(22);
        var message=activity.label("다운로드를 준비하는 중",14,MainActivity.SUB,false);
        body.addView(message);
        activity.gap(body,12);
        ProgressBar bar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        body.addView(bar,-1,activity.dp(14));
        progressDialog=activity.sheet("업데이트 다운로드",body).setNegativeButton("취소",(d,i)->cancelDownload()).create();
        progressDialog.setOnCancelListener(d->cancelDownload());
        activity.present(progressDialog);
        int ticket=++attempt;
        Context app=activity.getApplicationContext();
        download=worker.submit(()->{
            try {
                File apk=UpdateApk.prepare(app,update,percent->activity.runOnUiThread(()->{
                    if (ticket!=attempt || closed) return;
                    bar.setProgress(percent);
                    message.setText(percent==100?"APK 서명과 무결성 확인 중"
                        :activity.getString(R.string.update_download_percent,percent));
                }));
                activity.runOnUiThread(()->{
                    if (ticket!=attempt || closed) return;
                    prepared=apk;
                    clearDownload();
                    onFocus();
                });
            } catch (Exception failure) {
                activity.runOnUiThread(()->{
                    if (ticket!=attempt || closed) return;
                    clearDownload();
                    activity.toast("업데이트 파일을 받거나 검증하지 못했습니다.");
                });
            }
        });
    }

    private void clearDownload() {
        download=null;
        if (progressDialog!=null) {
            AlertDialog dialog=progressDialog;
            progressDialog=null;
            dialog.dismiss();
        }
    }

    private void cancelDownload() {
        attempt++;
        if (download!=null) download.cancel(true);
        clearDownload();
    }

    private void installPrepared() {
        File apk=prepared;
        prepared=null;
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            LinearLayout body=activity.column(16);
            body.addView(activity.label("설정에서 FullAuto100의 ‘이 출처 허용’을 켠 뒤 돌아오면 설치 화면이 열립니다.",MainActivity.BODY_SP,MainActivity.SUB,false));
            activity.present(activity.sheet("업데이트 설치 권한",body)
                .setNegativeButton("나중에",null)
                .setPositiveButton("설정 열기",(d,i)->openPermission(apk)));
            return;
        }
        Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".reports",apk);
        Intent install=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        install.setClipData(ClipData.newRawUri("FullAuto100",uri));
        try {
            activity.startActivity(install);
            returningFromUpdate=true;
        }
        catch (ActivityNotFoundException | SecurityException e) { activity.toast("Android 설치 화면을 열 수 없습니다."); }
    }

    private void openPermission(File apk) {
        try {
            returningFromSettings=true;
            prepared=apk;
            Intent intent=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName()));
            activity.startActivityForResult(intent,INSTALL_PERMISSION);
        } catch (ActivityNotFoundException | SecurityException e) {
            returningFromSettings=false;
            prepared=null;
            activity.toast("설치 권한 설정을 열 수 없습니다.");
        }
    }

    void activityResult(int request) {
        if (request!=INSTALL_PERMISSION || !returningFromSettings) return;
        returningFromSettings=false;
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            prepared=null;
            activity.toast("업데이트 설치 권한이 필요합니다.");
        }
        onFocus();
    }

    void close() {
        closed=true;
        if (updateDialog!=null) updateDialog.dismiss();
        cancelDownload();
        worker.shutdownNow();
    }
}
