package com.template.iconpack.update;

public enum UpdateState {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    WAITING_PERMISSION,
    INSTALLING,
    INSTALLED,
    FAILED
}
