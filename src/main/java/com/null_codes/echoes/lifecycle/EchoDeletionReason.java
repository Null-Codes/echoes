package com.null_codes.echoes.lifecycle;

public enum EchoDeletionReason {
    ADMIN_REQUEST,
    EXPIRATION,
    CHUNK_LIMIT_OVERFLOW,
    GLOBAL_LIMIT_OVERFLOW,
    WORLD_PURGE,
    PLUGIN_MAINTENANCE
}