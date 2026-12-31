package com.template.iconpack.ui.update;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.template.iconpack.R;
import com.template.iconpack.update.InstallCoordinator;
import com.template.iconpack.update.UpdateException;
import com.template.iconpack.update.UpdateManager;
import com.template.iconpack.update.UpdateManifest;
import com.template.iconpack.update.UpdateState;

import java.io.File;
import java.util.Locale;

public final class UpdateDialogCoordinator implements UpdateManager.Listener {
    private Activity activity;
    private AlertDialog dialog;
    private UpdateState dialogState;
    private boolean changelogVisible;
    private UpdateState pendingState;
    private String pendingMessage = "";
    private int deferredVersion;
    private boolean skipNextReady;

    public void attach(Activity activity) {
        this.activity = activity;
    }

    public void detach(Activity activity) {
        if (this.activity == activity) {
            dismiss();
            this.activity = null;
        }
    }

    public void setChangelogVisible(boolean visible) {
        changelogVisible = visible;
        if (!visible && pendingState != null) {
            UpdateState state = pendingState;
            String message = pendingMessage;
            pendingState = null;
            onUpdateState(state, message);
        }
    }

    public void forceShowCurrent() {
        Activity current = activity;
        if (current == null) return;
        UpdateManager manager = UpdateManager.get(current);
        onUpdateState(manager.getState(), "");
    }

    public void skipNextReadyDialog() {
        skipNextReady = true;
    }

    @Override
    public void onUpdateState(UpdateState state, String message) {
        Activity current = activity;
        if (current == null || current.isFinishing()) return;
        if (changelogVisible && state != UpdateState.FAILED && state != UpdateState.UP_TO_DATE) {
            pendingState = state;
            pendingMessage = message;
            return;
        }
        UpdateManager manager = UpdateManager.get(current);
        if (state == UpdateState.UP_TO_DATE) {
            if (!message.isEmpty()) Toast.makeText(current, message, Toast.LENGTH_SHORT).show();
            return;
        }
        if (state == UpdateState.FAILED) {
            if (dialogState == UpdateState.DOWNLOADING || dialogState == UpdateState.VERIFYING) {
                dismiss();
            }
            if (!message.isEmpty()) Toast.makeText(current, message, Toast.LENGTH_LONG).show();
            return;
        }
        if (state == UpdateState.UPDATE_AVAILABLE) {
            UpdateManifest manifest = manager.getCurrentManifest();
            if (manifest == null) return;
            if (!manager.wasLastCheckManual() && deferredVersion == manifest.getVersionCode()) return;
            showAvailable(current, manager, manifest, false);
        } else if (state == UpdateState.DOWNLOADING || state == UpdateState.VERIFYING) {
            showProgress(current, manager, message);
        } else if (state == UpdateState.READY_TO_INSTALL) {
            if (skipNextReady) {
                skipNextReady = false;
                return;
            }
            UpdateManifest manifest = manager.getCurrentManifest();
            if (manifest != null) showAvailable(current, manager, manifest, true);
        }
    }

    private void showAvailable(Activity current, UpdateManager manager,
                               UpdateManifest manifest, boolean ready) {
        if (dialog != null && dialogState == (ready
                ? UpdateState.READY_TO_INSTALL : UpdateState.UPDATE_AVAILABLE)) return;
        dismiss();
        String text = "版本 " + manifest.getVersionName() +
                " (" + manifest.getVersionCode() + ")\n大小: " +
                String.format(Locale.US, "%.2f MB", manifest.getSize() / 1048576.0) +
                "\n\n" + manifest.getChangelog();
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(current)
                .setTitle("发现新版本")
                .setMessage(text)
                .setNegativeButton("稍后", (value, which) -> {
                    deferredVersion = manifest.getVersionCode();
                    dialog = null;
                });
        if (ready) {
            builder.setPositiveButton("安装更新", (value, which) -> install(current, manager));
        } else {
            builder.setPositiveButton("下载更新", (value, which) -> {
                manager.startDownload();
                showProgress(current, manager, "准备下载");
            });
        }
        dialogState = ready ? UpdateState.READY_TO_INSTALL : UpdateState.UPDATE_AVAILABLE;
        dialog = builder.show();
    }

    private void showProgress(Activity current, UpdateManager manager, String message) {
        if (dialog != null && (dialogState == UpdateState.DOWNLOADING ||
                dialogState == UpdateState.VERIFYING)) {
            updateProgress(message);
            return;
        }
        dismiss();
        View view = LayoutInflater.from(current)
                .inflate(R.layout.dialog_update_download, null, false);
        AlertDialog created = new MaterialAlertDialogBuilder(current)
                .setTitle("正在下载更新")
                .setView(view)
                .setNegativeButton("取消下载", (value, which) -> manager.cancelDownload())
                .setOnCancelListener(value -> dialog = null)
                .create();
        dialog = created;
        dialogState = UpdateState.DOWNLOADING;
        created.show();
        updateProgress(message);
    }

    private void updateProgress(String message) {
        if (dialog == null) return;
        TextView status = dialog.findViewById(R.id.update_download_status);
        ProgressBar progress = dialog.findViewById(R.id.update_download_progress);
        if (status == null || progress == null) return;
        status.setText(message);
        String[] parts = message == null ? new String[0] : message.split(" ");
        for (String part : parts) {
            if (!part.contains("/")) continue;
            String[] values = part.split("/");
            try {
                long downloaded = Long.parseLong(values[0]);
                long total = Long.parseLong(values[1]);
                if (total > 0) progress.setProgress((int) (downloaded * 1000 / total));
            } catch (Exception ignored) {}
        }
    }

    private void install(Activity current, UpdateManager manager) {
        File apk = manager.getReadyFile();
        UpdateManifest manifest = manager.getCurrentManifest();
        if (apk == null || manifest == null) return;
        try {
            dismiss();
            UpdateState state = new InstallCoordinator(current, manager).install(apk, manifest);
            if (state == UpdateState.WAITING_PERMISSION) {
                Toast.makeText(current, "请允许安装未知应用，返回后继续安装", Toast.LENGTH_LONG).show();
            }
        } catch (UpdateException error) {
            if (apk.exists()) apk.delete();
            Toast.makeText(current, error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    public void dismiss() {
        if (dialog != null) {
            dialog.setOnCancelListener(null);
            dialog.dismiss();
            dialog = null;
        }
        dialogState = null;
    }
}
