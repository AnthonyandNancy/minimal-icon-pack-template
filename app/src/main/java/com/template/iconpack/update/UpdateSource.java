package com.template.iconpack.update;

public interface UpdateSource {
    String platform();

    ReleaseList listStableReleases(UpdateSourceConfig config)
            throws UpdateException;

    byte[] downloadSmallAsset(ReleaseAsset asset, int maxBytes)
            throws UpdateException;

    boolean assetExists(ReleaseAsset asset) throws UpdateException;
}
