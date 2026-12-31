package dev.fullauto.mobile;

import android.content.Context;
import android.content.pm.Signature;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class UpdateTest {
    @Test public void updateOfferWaitsForIdleAndAppearsOnceAcrossFocusChanges() throws Exception {
        var controller=org.robolectric.Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        controller.windowFocusChanged(true);
        var idle=new java.util.concurrent.atomic.AtomicBoolean(false);
        UpdateFlow updates=new UpdateFlow(activity,idle::get);
        try {
            var latest=Releases.select(new JSONArray().put(release("99.0.0",false)));
            updates.showResult(latest);
            assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
            idle.set(true);
            updates.onFocus();
            var dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            updates.onFocus();
            assertSame(dialog,org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
            dialog.dismiss();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            updates.onFocus();
            assertFalse(dialog.isShowing());
            assertSame(dialog,org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
        } finally {
            updates.close();
            controller.pause().stop().destroy();
        }
    }

    private static final String DIGEST="sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final byte[] APK_BYTES="abc".getBytes(StandardCharsets.UTF_8);

    private static JSONObject release(String version,boolean preview) throws JSONException {
        String tag="android-v"+version, name="FullAuto100-Android-v"+version+".apk";
        var asset=new JSONObject().put("name",name).put("state","uploaded").put("size",3)
            .put("digest",DIGEST).put("browser_download_url",Releases.BASE+"/download/"+tag+"/"+name);
        return new JSONObject().put("tag_name",tag).put("prerelease",preview).put("assets",new JSONArray().put(asset));
    }

    @Test public void selectsLatestStableAndroidApkAndRejectsLookalikeAsset() throws Exception {
        JSONArray releases=new JSONArray().put(release("1.11.0",true)).put(release("1.10.0",false))
            .put(release("1.9.0",false)).put(release("9.0.0",false).put("tag_name","v9.0.0"))
            .put(release("8.0.0",false).put("draft",true));
        JSONObject lookalike=release("5.0.0",false);
        lookalike.getJSONArray("assets").getJSONObject(0).put("browser_download_url","https://example.test/fake.apk");
        releases.put(lookalike);
        Releases.Update update=Releases.select(releases);
        assertEquals("1.10.0",update.version());
        assertTrue(update.downloadable());
        assertEquals(Releases.BASE+"/tag/android-v1.10.0",update.page());
    }

    @Test public void checksEveryByteBeforeHandingPackageToInstaller() throws Exception {
        Releases.Update release=Releases.select(new JSONArray().put(release("1.10.0",false)));
        ByteArrayOutputStream target=new ByteArrayOutputStream();
        AtomicInteger percent=new AtomicInteger();
        UpdateApk.checkedCopy(new ByteArrayInputStream(APK_BYTES),target,release,percent::set);
        assertArrayEquals(APK_BYTES,target.toByteArray());
        assertEquals(100,percent.get());
        for (String broken:new String[]{"ab","abd","abcd"}) {
            assertThrows(IOException.class,()->UpdateApk.checkedCopy(
                new ByteArrayInputStream(broken.getBytes(StandardCharsets.UTF_8)),new ByteArrayOutputStream(),release,x->{}));
        }
    }

    @Test public void restrictsRedirectsAndSigningKeys() throws Exception {
        assertTrue(UpdateApk.allowed(new URL(Releases.BASE+"/download/android-v1.10.0/app.apk")));
        assertTrue(UpdateApk.allowed(new URL("https://release-assets.githubusercontent.com/example")));
        for (String bad:new String[]{"https://github.com.evil.test/","http://github.com/",
                "https://release-assets.githubusercontent.com:8443/", "https://github.com/other/repo/releases/download/test.apk"}) {
            assertFalse(UpdateApk.allowed(new URL(bad)));
        }
        Signature own=new Signature(new byte[]{3}), other=new Signature(new byte[]{4});
        assertTrue(UpdateApk.sameSigners(new Signature[]{own},new Signature[]{own}));
        assertFalse(UpdateApk.sameSigners(new Signature[]{own},new Signature[]{other}));
        assertFalse(UpdateApk.sameSigners(new Signature[]{own},new Signature[0]));
    }

    @Test public void migratesOldVersionOnlyCacheAndReadsVerifiedMetadata() throws Exception {
        var prefs=RuntimeEnvironment.getApplication().getSharedPreferences("update-test",Context.MODE_PRIVATE);
        // The old "apk" preference has no checksum and cannot replace the new record.
        prefs.edit().putString("apk","5.0.0").putLong("checked",System.currentTimeMillis())
            .putLong("verifiedReleaseChecked",System.currentTimeMillis())
            .putString("verifiedRelease",new JSONArray().put(release("1.10.0",false)).toString()).commit();
        assertEquals("1.10.0",Releases.cached(prefs).version());
    }

    @Test public void verifiesPublicReleaseDownloadWhenLiveInputsAreProvided() throws Exception {
        String folder=System.getenv("FULLAUTO_UPDATE_VERIFY");
        org.junit.Assume.assumeTrue(folder!=null);
        var path=Paths.get(folder);
        Releases.Update release=Releases.select(new JSONArray(
            new String(Files.readAllBytes(path.resolve("release.json")),StandardCharsets.UTF_8)));
        assertEquals("1.4.1",release.version());
        var downloaded=Files.createTempFile(path,"updater-test-",".apk");
        try {
            UpdateApk.download(release,downloaded.toFile(),x->{});
            assertEquals(release.size(),Files.size(downloaded));
            assertArrayEquals(Files.readAllBytes(path.resolve("public.apk")),Files.readAllBytes(downloaded));
        } finally { Files.deleteIfExists(downloaded); }
    }
}
