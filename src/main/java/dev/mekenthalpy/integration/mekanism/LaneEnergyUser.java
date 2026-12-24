package dev.mekenthalpy.integration.mekanism;

/** Lets a machine's energy buffer grow with its speed. */
public interface LaneEnergyUser {
    /**
     * Joules every lane together would spend this tick at its present speed, counted even while the buffer is too empty to pay.
     * Recorded by the machine's last server tick, so reading it is free and never asks for the buffer's capacity.
     */
    long mekenthalpy$laneUsage();
}
