package cn.howxu.mmcr.internal.capability;

import cn.howxu.mmcr.publicapi.runtime.MachineStorageSnapshot;

/** Read-only physical source slot. Ordinary recipe availability can be zero in a filled typed vessel. */
public interface SourceStorageInspection {
    MachineStorageSnapshot inspectSourceStorage();
}
