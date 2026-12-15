package com.elementalchains;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Persistent per-player data (tracked by UUID). */
public final class PlayerData {
    final UUID uuid;
    final EnumSet<ChainType> owned = EnumSet.noneOf(ChainType.class);
    ChainType equipped;
    /** 1 = Tier I, 2 = Tier II (evolved). Only meaningful while a chain is bound. */
    int tier = 1;
    long boundAt;
    boolean hudEnabled = true;
    /** ability id -> epoch millis when the cooldown ends. */
    final Map<String, Long> cooldowns = new HashMap<>();

    PlayerData(UUID uuid) {
        this.uuid = uuid;
    }
}
