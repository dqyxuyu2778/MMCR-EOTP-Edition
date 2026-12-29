package dev.eotp.core.integration.refiner;

import dev.eotp.core.compat.aurora.PortContents;

public interface RefinerPort {
    PortContents eotp$sourceStore();
}
