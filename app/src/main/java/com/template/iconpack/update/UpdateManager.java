package com.template.iconpack.update;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.io.File;
import java.util.concurrent.CopyOnWriteArrayList;

public final class UpdateManager {
    public interface Listener {
        void onUpdateState(UpdateState state, String message);
    }

    private static volatile UpdateManager instance;
    private final Context context;
    private final UpdateStateStore store;
    private final UpdateHttpClient http;
    private final Map<String, UpdateSource> sources;
    private final ExecutorService checkExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService sourceExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile UpdateState state = UpdateState.IDLE;
    private volatile List<UpdateCandidate> currentMirrors = Collections.emptyList();
    private volatile UpdateDownloader downloader;
    private volatile boolean lastCheckManual;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private UpdateManager(Context context) {
        this.context = context.getApplicationContext();
        this.store = new UpdateStateStore(this.context);
        this.http = new UpdateHttpClient(store);
        List<UpdateSource> list = new ArrayList<>();
        list.add(new GitHubUpdateSource(http));
        list.add(new GiteeUpdateSource(http));
        java.util.LinkedHashMap<String, UpdateSource> map = new java.util.LinkedHashMap<>();
        for (UpdateSource source : list) map.put(source.platform(), source);
        this.sources = Collections.unmodifiableMap(map);
        try {
            String saved = store.getString("state", UpdateState.IDLE.name());
            state = UpdateState.valueOf(saved);
        } catch (Exception ignored) {
            state = UpdateState.IDLE;
        }
        restoreTarget();
    }

    public static UpdateManager get(Context context) {
        if (instance == null) {
            synchronized (UpdateManager.class) {
                if (instance == null) instance = new UpdateManager(context);
            }
        }
        return instance;
    }

    public void setListener(Listener listener) {
        listeners.clear();
        if (listener != null) addListener(listener);
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
        if (listener != null) listener.onUpdateState(state, "");
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public UpdateState getState() {
        return state;
    }

    public List<UpdateCandidate> getCurrentMirrors() {
        return currentMirrors;
    }

    public UpdateManifest getCurrentManifest() {
        UpdateCandidate primary = currentMirrors.isEmpty() ? null : currentMirrors.get(0);
        return primary == null ? null : primary.getManifest();
    }

    public File getReadyFile() {
        String path = store.getString("ready_path", "");
        return path.isEmpty() ? null : new File(path);
    }

    public void check(final boolean manual) {
        lastCheckManual = manual;
        if (state == UpdateState.DOWNLOADING || state == UpdateState.VERIFYING ||
                state == UpdateState.READY_TO_INSTALL || state == UpdateState.WAITING_PERMISSION ||
                state == UpdateState.INSTALLING) {
            notifyCurrent(manual ? currentMessage() : "");
            return;
        }
        if (!manual && (state == UpdateState.DOWNLOADING || state == UpdateState.VERIFYING ||
                state == UpdateState.READY_TO_INSTALL || state == UpdateState.WAITING_PERMISSION ||
                state == UpdateState.INSTALLING)) {
            return;
        }
        if (state == UpdateState.CHECKING) return;
        setState(UpdateState.CHECKING, manual ? "正在检查..." : "");
        checkExecutor.execute(new Runnable() {
            @Override
            public void run() {
                performCheck(manual);
            }
        });
    }

    public void startDownload() {
        final UpdateManifest manifest = getCurrentManifest();
        if (manifest == null || currentMirrors.isEmpty()) {
            setState(UpdateState.FAILED, "没有可下载的更新");
            return;
        }
        if (state == UpdateState.DOWNLOADING || state == UpdateState.VERIFYING) return;
        setState(UpdateState.DOWNLOADING, "准备下载");
        downloadExecutor.execute(new Runnable() {
            @Override
            public void run() {
                UpdateDownloader active = new UpdateDownloader();
                downloader = active;
                File directory = new File(context.getFilesDir(), "updates");
                try {
                    File apk = active.download(
                            manifest,
                            currentMirrors,
                            directory,
                            new UpdateDownloader.Progress() {
                                @Override
                                public void onProgress(long downloaded, long total, String status) {
                                    String message = status + " " + downloaded + "/" + total;
                                    mainHandler.post(() -> {
                                        for (Listener current : listeners) {
                                            current.onUpdateState(UpdateState.DOWNLOADING, message);
                                        }
                                    });
                                }
                            }
                    );
                    setState(UpdateState.VERIFYING, "正在校验 APK");
                    new ApkVerifier(context).verify(apk, manifest);
                    store.putString("ready_path", apk.getAbsolutePath());
                    setState(UpdateState.READY_TO_INSTALL, "下载并校验完成");
                } catch (UpdateException error) {
                    setState(UpdateState.FAILED, error.getMessage());
                } catch (Exception error) {
                    setState(UpdateState.FAILED, "下载或校验失败");
                } finally {
                    downloader = null;
                }
            }
        });
    }

    public void cancelDownload() {
        UpdateDownloader active = downloader;
        if (active != null) active.cancel();
    }

    private void performCheck(boolean manual) {
        UpdateConfig config = UpdateConfig.load(context);
        if (!config.hasSources()) {
            setState(UpdateState.IDLE, "");
            return;
        }
        List<Future<SourceResult>> futures = new ArrayList<>();
        for (final UpdateSourceConfig sourceConfig : config.getSources()) {
            final UpdateSource source = sources.get(sourceConfig.getPlatform());
            if (source == null) continue;
            futures.add(sourceExecutor.submit(new Callable<SourceResult>() {
                @Override
                public SourceResult call() {
                    try {
                        ReleaseList list = source.listStableReleases(sourceConfig);
                        if (!list.isComplete()) {
                            return SourceResult.failed("发行列表未扫描完整");
                        }
                        return SourceResult.success(source, sourceConfig, list.getReleases());
                    } catch (Exception error) {
                        return SourceResult.failed(
                                error.getMessage() == null ? "发行源查询失败" : error.getMessage()
                        );
                    }
                }
            }));
        }

        List<UpdateCandidate> candidates = new ArrayList<>();
        int succeededSources = 0;
        List<String> failures = new ArrayList<>();
        int installedVersion = installedVersionCode();
        for (Future<SourceResult> future : futures) {
            try {
                SourceResult result = future.get();
                if (!result.success) {
                    failures.add(result.error);
                    continue;
                }
                succeededSources++;
                candidates.addAll(loadCandidates(result));
            } catch (Exception error) {
                failures.add("发行源查询失败");
            }
        }

        if (candidates.isEmpty()) {
            if (succeededSources == config.getSources().size()) {
                setState(UpdateState.UP_TO_DATE, manual ? "当前已是最新版本" : "");
            } else {
                setState(UpdateState.FAILED, manual ? firstFailure(failures) : "");
            }
            return;
        }
        UpdateSelector.Result selected = UpdateSelector.select(candidates, installedVersion);
        if (selected.getStatus() == UpdateSelector.Status.CONFLICT) {
            setState(UpdateState.FAILED, selected.getError());
            return;
        }
        if (selected.getStatus() == UpdateSelector.Status.UP_TO_DATE) {
            if (failures.isEmpty()) {
                setState(UpdateState.UP_TO_DATE, manual ? "当前已是最新版本" : "");
            } else {
                setState(UpdateState.FAILED, manual ? firstFailure(failures) : "");
            }
            return;
        }
        currentMirrors = selected.getMirrors();
        persistTarget(currentMirrors);
        setState(UpdateState.UPDATE_AVAILABLE, "");
    }

    private List<UpdateCandidate> loadCandidates(SourceResult result) {
        List<UpdateCandidate> candidates = new ArrayList<>();
        for (ReleaseInfo release : result.releases) {
            if (release.isDraft() || release.isPrerelease()) continue;
            ReleaseAsset apk = findAsset(release, UpdateManifest.FILE_NAME);
            ReleaseAsset update = findAsset(release, "update.json");
            if (apk == null || update == null) continue;
            try {
                byte[] bytes = result.source.downloadSmallAsset(update, 512 * 1024);
                UpdateManifest manifest = UpdateManifest.fromJson(
                        new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                );
                if (!context.getPackageName().equals(manifest.getPackageName())) continue;
                if (manifest.getVersionCode() <= installedVersionCode()) continue;
                if (apk.getSize() > 0 && apk.getSize() != manifest.getSize()) continue;
                if (manifest.getMinSdkVersion() != null &&
                        Build.VERSION.SDK_INT < manifest.getMinSdkVersion()) continue;
                if (!result.source.assetExists(apk)) continue;
                candidates.add(new UpdateCandidate(
                        result.config, release, manifest, update, apk
                ));
            } catch (Exception ignored) {}
        }
        return candidates;
    }

    private void persistTarget(List<UpdateCandidate> mirrors) {
        try {
            JSONArray array = new JSONArray();
            for (UpdateCandidate candidate : mirrors) {
                JSONObject item = new JSONObject();
                item.put("platform", candidate.getSource().getPlatform());
                item.put("apkUrl", candidate.getApkAsset().getDownloadUrl());
                item.put("manifestUrl", candidate.getManifestAsset().getDownloadUrl());
                item.put("versionCode", candidate.getManifest().getVersionCode());
                item.put("versionName", candidate.getManifest().getVersionName());
                item.put("size", candidate.getManifest().getSize());
                item.put("sha256", candidate.getManifest().getSha256());
                item.put("changelog", candidate.getManifest().getChangelog());
                array.put(item);
            }
            store.putString("target_mirrors", array.toString());
            store.putLong("target_version", mirrors.get(0).getManifest().getVersionCode());
        } catch (Exception ignored) {}
    }

    private void restoreTarget() {
        try {
            String raw = store.getString("target_mirrors", "");
            if (raw.isEmpty()) return;
            JSONArray array = new JSONArray(raw);
            List<UpdateCandidate> restored = new ArrayList<>();
            for (int index = 0; index < array.length(); index++) {
                JSONObject item = array.getJSONObject(index);
                UpdateSourceConfig source = new UpdateSourceConfig(
                        item.getString("platform"), "restored", "restored");
                String manifestJson = "{\"schemaVersion\":1," +
                        "\"packageName\":\"" + context.getPackageName() + "\"," +
                        "\"versionCode\":" + item.getInt("versionCode") + "," +
                        "\"versionName\":" + JSONObject.quote(item.getString("versionName")) + "," +
                        "\"fileName\":\"app-release.apk\"," +
                        "\"size\":" + item.getLong("size") + "," +
                        "\"sha256\":\"" + item.getString("sha256") + "\"," +
                        "\"changelog\":" + JSONObject.quote(item.optString("changelog", "")) + "}";
                UpdateManifest manifest = UpdateManifest.fromJson(manifestJson);
                ReleaseAsset apk = new ReleaseAsset(0, "app-release.apk",
                        item.getString("apkUrl"), manifest.getSize(), "", "");
                ReleaseAsset update = new ReleaseAsset(0, "update.json",
                        item.getString("manifestUrl"), 0, "", "");
                restored.add(new UpdateCandidate(
                        source,
                        new ReleaseInfo(0, "v" + manifest.getVersionCode(),
                                false, false, "", "", "", Collections.emptyList()),
                        manifest,
                        update,
                        apk
                ));
            }
            currentMirrors = restored;
        } catch (Exception ignored) {
            currentMirrors = Collections.emptyList();
        }
    }

    private ReleaseAsset findAsset(ReleaseInfo release, String name) {
        for (ReleaseAsset asset : release.getAssets()) {
            if (name.equals(asset.getName()) && asset.getDownloadUrl() != null &&
                    !asset.getDownloadUrl().isEmpty()) return asset;
        }
        return null;
    }

    private int installedVersionCode() {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return (int) Math.min(Integer.MAX_VALUE, info.getLongVersionCode());
            }
            return info.versionCode;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void setState(UpdateState next, String message) {
        state = next;
        store.putString("state", next.name());
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener current : listeners) {
                    current.onUpdateState(next, message);
                }
            }
        });
    }

    private void notifyCurrent(String message) {
        final UpdateState currentState = state;
        mainHandler.post(() -> {
            for (Listener current : listeners) {
                current.onUpdateState(currentState, message);
            }
        });
    }

    private String currentMessage() {
        UpdateManifest manifest = getCurrentManifest();
        return manifest == null ? "" : "v" + manifest.getVersionName();
    }

    public boolean consumeAutoCheckSuppression() {
        if (!store.getBoolean("suppress_auto_once", false)) return false;
        store.putBoolean("suppress_auto_once", false);
        return true;
    }

    public boolean wasLastCheckManual() {
        return lastCheckManual;
    }

    public void persistExternalFlow(UpdateState externalState, File apk, UpdateManifest manifest) {
        store.putBoolean("suppress_auto_once", true);
        store.putString("external_flow", externalState.name());
        if (apk != null) store.putString("ready_path", apk.getAbsolutePath());
        if (manifest != null) store.putLong("pending_install_version", manifest.getVersionCode());
        setState(externalState, "");
    }

    public long getPendingInstallVersion() {
        return store.getLong("pending_install_version", 0);
    }

    public void reconcilePendingInstall() {
        long pending = getPendingInstallVersion();
        if (pending <= 0) return;
        int installed = installedVersionCode();
        if (installed >= pending) {
            File ready = getReadyFile();
            if (ready != null) ready.delete();
            store.remove("ready_path");
            store.remove("pending_install_version");
            store.remove("external_flow");
            setState(UpdateState.INSTALLED, "安装成功");
        } else {
            File ready = getReadyFile();
            if (ready != null && ready.isFile()) {
                setState(UpdateState.READY_TO_INSTALL, "");
            } else {
                store.remove("pending_install_version");
                setState(UpdateState.IDLE, "");
            }
        }
    }

    public boolean shouldResumePermissionInstall() {
        return "WAITING_PERMISSION".equals(store.getString("external_flow", ""));
    }

    public void restoreReadyAfterPermissionDenied() {
        store.remove("external_flow");
        File ready = getReadyFile();
        if (ready != null && ready.isFile()) {
            setState(UpdateState.READY_TO_INSTALL, "");
        }
    }

    private static String firstFailure(List<String> failures) {
        return failures.isEmpty() ? "检查更新失败" : failures.get(0);
    }

    private static final class SourceResult {
        final boolean success;
        final UpdateSource source;
        final UpdateSourceConfig config;
        final List<ReleaseInfo> releases;
        final String error;

        private SourceResult(boolean success, UpdateSource source, UpdateSourceConfig config,
                             List<ReleaseInfo> releases, String error) {
            this.success = success;
            this.source = source;
            this.config = config;
            this.releases = releases;
            this.error = error;
        }

        static SourceResult success(UpdateSource source, UpdateSourceConfig config,
                                    List<ReleaseInfo> releases) {
            return new SourceResult(true, source, config, releases, "");
        }

        static SourceResult failed(String error) {
            return new SourceResult(false, null, null, Collections.emptyList(), error);
        }
    }
}
