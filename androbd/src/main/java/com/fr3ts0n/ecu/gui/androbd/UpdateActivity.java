package com.fr3ts0n.ecu.gui.androbd;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Public GitHub releases; no personal access token in the APK. */
public class UpdateActivity extends AppCompatActivity {
    private static final String REPO = "https://github.com/Gitskrap/OBD-/releases/download/";
    private static final String API = "https://api.github.com/repos/Gitskrap/OBD-/releases/latest";
    private static final String APK = "OBDPlus.apk";
    private static final long APK_LIMIT = 150L * 1024 * 1024;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView status;
    private Button check, download;
    private String tag, expectedHash;
    private long offeredCode;
    private File verified;

    @Override public void onCreate(Bundle state) {
        SettingsActivity.applyLocale(this);
        super.onCreate(state);
        setTitle(R.string.obd_update_title);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = (int)(16 * getResources().getDisplayMetrics().density);
        root.setPadding(p,p,p,p);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(p + bars.left, p + bars.top, p + bars.right, p + bars.bottom);
            return insets;
        });
        TextView version = new TextView(this);
        version.setText(getString(R.string.obd_update_installed, BuildConfig.VERSION_NAME));
        root.addView(version);
        status = new TextView(this);
        status.setPadding(0,p,0,p);
        root.addView(status);
        check = new Button(this);
        check.setText(R.string.obd_update_check);
        root.addView(check);
        download = new Button(this);
        download.setText(R.string.obd_update_download);
        download.setEnabled(false);
        root.addView(download);
        check.setOnClickListener(v -> checkRelease());
        download.setOnClickListener(v -> {
            if (verified != null) install(); else fetchApk();
        });
        setContentView(root);
        checkRelease();
    }

    private void busy(int message) {
        check.setEnabled(false);
        download.setEnabled(false);
        status.setText(message);
    }

    private void report(String message, boolean allowDownload) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            status.setText(message);
            check.setEnabled(true);
            download.setEnabled(allowDownload);
        });
    }

    private void checkRelease() {
        verified = null;
        tag = null;
        download.setText(R.string.obd_update_download);
        busy(R.string.obd_update_checking);
        worker.execute(() -> {
            try {
                JSONObject release = new JSONObject(readText(API, 1024 * 1024));
                String t = release.getString("tag_name");
                if (!t.matches("v[0-9]+\\.[0-9]+\\.[0-9]+")) throw new IOException("Invalid release tag");
                JSONObject manifest = new JSONObject(readText(REPO + t + "/update.json", 16384));
                long code = manifest.getLong("versionCode");
                String hash = manifest.getString("sha256");
                if (!t.equals("v" + manifest.getString("versionName")) ||
                    !APK.equals(manifest.getString("apk")) || !hash.matches("[a-fA-F0-9]{64}"))
                    throw new IOException("Invalid update metadata");
                if (code <= BuildConfig.VERSION_CODE) {
                    report(getString(R.string.obd_update_current), false);
                    return;
                }
                tag = t;
                offeredCode = code;
                expectedHash = hash;
                report(getString(R.string.obd_update_available, t), true);
            } catch (Exception e) {
                report(getString(R.string.obd_update_check_failed), false);
            }
        });
    }

    private void fetchApk() {
        if (tag == null) return;
        busy(R.string.obd_update_downloading);
        final String url = REPO + tag + "/" + APK;
        final String hash = expectedHash;
        final long code = offeredCode;
        worker.execute(() -> {
            File dir = new File(getCacheDir(), "updates");
            File file = new File(dir, APK);
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cache");
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                HttpURLConnection c = connect(url);
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(file)) {
                    byte[] buf = new byte[32768];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (Thread.currentThread().isInterrupted() || (total += n) > APK_LIMIT)
                            throw new IOException("Download interrupted or too large");
                        digest.update(buf, 0, n);
                        out.write(buf, 0, n);
                    }
                } finally { c.disconnect(); }
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
                if (!hash.equalsIgnoreCase(hex.toString())) throw new IOException("SHA-256");
                validateApk(file, code);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    verified = file;
                    check.setEnabled(true);
                    download.setEnabled(true);
                    download.setText(R.string.obd_update_install);
                    status.setText(R.string.obd_update_verified);
                    install();
                });
            } catch (Exception e) {
                if (file.exists() && !file.delete()) file.deleteOnExit();
                report(getString(R.string.obd_update_download_failed), true);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void validateApk(File file, long code) throws Exception {
        PackageManager pm = getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo candidate = pm.getPackageArchiveInfo(file.getAbsolutePath(), flags);
        PackageInfo installed = pm.getPackageInfo(getPackageName(), flags);
        if (candidate == null || !getPackageName().equals(candidate.packageName))
            throw new IOException("Package");
        long candidateCode = Build.VERSION.SDK_INT >= 28 ? candidate.getLongVersionCode() : candidate.versionCode;
        if (candidateCode != code || candidateCode <= BuildConfig.VERSION_CODE)
            throw new IOException("Version");
        Signature[] a = Build.VERSION.SDK_INT >= 28 ? candidate.signingInfo.getApkContentsSigners() : candidate.signatures;
        Signature[] b = Build.VERSION.SDK_INT >= 28 ? installed.signingInfo.getApkContentsSigners() : installed.signatures;
        if (a == null || b == null || a.length == 0 || !new HashSet<>(Arrays.asList(a)).equals(new HashSet<>(Arrays.asList(b))))
            throw new IOException("Signature");
    }

    private void install() {
        if (verified == null || !verified.isFile()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                status.setText(R.string.obd_update_permission);
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", verified);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) { status.setText(R.string.obd_update_install_failed); }
    }

    private static String readText(String url, int limit) throws IOException {
        HttpURLConnection c = connect(url);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > limit) throw new IOException("Response too large");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { c.disconnect(); }
    }

    private static HttpURLConnection connect(String address) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i < 6; i++) {
            String h = url.getHost();
            if (!"https".equals(url.getProtocol()) || !("api.github.com".equals(h) ||
                "github.com".equals(h) || "release-assets.githubusercontent.com".equals(h) ||
                "objects.githubusercontent.com".equals(h)))
                throw new IOException("Unexpected download host");
            HttpURLConnection c = (HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "OBDPlus-Android");
            int response = c.getResponseCode();
            if (response == 200) return c;
            String location = c.getHeaderField("Location");
            c.disconnect();
            if (response >= 300 && response < 400 && location != null) url = new URL(url, location);
            else throw new IOException("HTTP " + response);
        }
        throw new IOException("Too many redirects");
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
