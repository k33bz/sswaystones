/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.storage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class PlayerData {
    // A set, in discovery order: the viewer asks "has this player found it?"
    // once per waystone on the server every time it opens, and saves written
    // before 1.3.2+k33bz.10 can hold the same hash twice
    private final LinkedHashSet<String> discoveredWaystones;

    public PlayerData() {
        this(List.of());
    }

    public PlayerData(List<String> discoveredWaystones) {
        this.discoveredWaystones = new LinkedHashSet<>(discoveredWaystones);
    }

    // Each waystone is listed once. Placing a waystone used to add it twice (once
    // on creation, once on the
    // first right-click), and forgetting removed only one copy, so a forgotten
    // waystone stayed usable
    public void discover(String hash) {
        if (discoveredWaystones.add(hash))
            StorageChanges.mark();
    }

    public void forget(String hash) {
        if (discoveredWaystones.remove(hash))
            StorageChanges.mark();
    }

    public boolean hasDiscovered(String hash) {
        return discoveredWaystones.contains(hash);
    }

    public List<String> getDiscoveredWaystones() {
        return new ArrayList<>(discoveredWaystones);
    }

    public static final Codec<PlayerData> CODEC = RecordCodecBuilder.create(instance -> instance
            .group(Codec.STRING.listOf().fieldOf("discovered_waystones").forGetter(PlayerData::getDiscoveredWaystones))
            .apply(instance, PlayerData::new));

}
