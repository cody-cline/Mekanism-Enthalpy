package dev.mekenthalpy.machine;

import net.minecraft.server.level.ServerPlayer;

public interface ExperienceSource {
    int storedExperience();

    void takeExperience(int amount);

    default boolean claimStoredExperience(ServerPlayer player) {
        int points = storedExperience();
        if (points <= 0) {
            return false;
        }
        takeExperience(points);
        player.giveExperiencePoints(points);
        return true;
    }
}
