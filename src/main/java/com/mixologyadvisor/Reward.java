package com.mixologyadvisor;

public enum Reward
{
    ALCHEMISTS_AMULET("Alchemist's amulet", new int[] {6900, 5650, 7400}),
    POTION_STORAGE("Potion storage", new int[] {7750, 6300, 8950}),
    PRESCRIPTION_GOGGLES("Prescription goggles", new int[] {8600, 7000, 9350}),
    REAGENT_POUCH("Reagent pouch", new int[] {13800, 11200, 15100}),
    CHUGGING_BARREL("Chugging barrel", new int[] {17250, 14000, 18600}),
    ALCHEMIST_LABCOAT("Alchemist labcoat", new int[] {2250, 2800, 3700}),
    ALCHEMIST_PANTS("Alchemist pants", new int[] {2250, 2800, 3700}),
    ALCHEMIST_GLOVES("Alchemist gloves", new int[] {2250, 2800, 3700}),
    FULL_ALCHEMIST_OUTFIT("Full alchemist outfit", new int[] {6750, 8400, 11100}),
    ALDARIUM("Aldarium", new int[] {80, 60, 90}),
    APPRENTICE_POTION_PACK("Apprentice potion pack", new int[] {420, 70, 30}),
    ADEPT_POTION_PACK("Adept potion pack", new int[] {180, 440, 70}),
    EXPERT_POTION_PACK("Expert potion pack", new int[] {410, 320, 480}),
    CUSTOM_TOTALS("Custom totals", new int[] {0, 0, 0});

    final String label;
    final int[] value;
    Reward(String label, int[] value)
    {
        this.label = label;
        this.value = value;
    }
    @Override public String toString()
    {
        return label;
    }
}
