package com.template.iconpack.update;

public final class UpdateCandidate {
    private final UpdateSourceConfig source;
    private final ReleaseInfo release;
    private final UpdateManifest manifest;
    private final ReleaseAsset manifestAsset;
    private final ReleaseAsset apkAsset;

    public UpdateCandidate(UpdateSourceConfig source, ReleaseInfo release,
                           UpdateManifest manifest, ReleaseAsset manifestAsset,
                           ReleaseAsset apkAsset) {
        this.source = source;
        this.release = release;
        this.manifest = manifest;
        this.manifestAsset = manifestAsset;
        this.apkAsset = apkAsset;
    }

    public UpdateSourceConfig getSource() { return source; }
    public ReleaseInfo getRelease() { return release; }
    public UpdateManifest getManifest() { return manifest; }
    public ReleaseAsset getManifestAsset() { return manifestAsset; }
    public ReleaseAsset getApkAsset() { return apkAsset; }
}
