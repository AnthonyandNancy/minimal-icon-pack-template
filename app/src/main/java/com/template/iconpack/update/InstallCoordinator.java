package com.template.iconpack.update;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import java.io.File;

public final class InstallCoordinator {
    private final Activity activity;
    private final UpdateManager manager;

    public InstallCoordinator(Activity activity, UpdateManager manager) {
        this.activity = activity;
        this.manager = manager;
    }

    public UpdateState install(File apk, UpdateManifest manifest) throws UpdateException {
        new ApkVerifier(activity).verify(apk, manifest);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.getPackageManager().canRequestPackageInstalls()) {
            manager.persistExternalFlow(
                    UpdateState.WAITING_PERMISSION, apk, manifest);
            Intent settings = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())
            );
            activity.startActivity(settings);
            return UpdateState.WAITING_PERMISSION;
        }
        launch(apk, manifest);
        return UpdateState.INSTALLING;
    }

    public boolean resumeAfterPermission(File apk, UpdateManifest manifest)
            throws UpdateException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.getPackageManager().canRequestPackageInstalls()) {
            return false;
        }
        launch(apk, manifest);
        return true;
    }

    private void launch(File apk, UpdateManifest manifest) {
        manager.persistExternalFlow(UpdateState.INSTALLING, apk, manifest);
        Uri uri = FileProvider.getUriForFile(
                activity,
                activity.getPackageName() + ".fileprovider",
                apk
        );
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newUri(
                activity.getContentResolver(),
                activity.getString(com.template.iconpack.R.string.app_name),
                uri
        ));
        activity.startActivity(intent);
    }
}
