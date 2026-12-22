package com.mixologyadvisor;

public enum Lye
{
    RANARR_WEED("Ranarr weed", 26),
    AVANTOE("Avantoe", 30),
    TOADFLAX("Toadflax", 32),
    KWUARM("Kwuarm", 33),
    SNAPDRAGON("Snapdragon", 40);

    final String label;
    final int value;
    Lye(String label, int value)
    {
        this.label = label;
        this.value = value;
    }
    @Override public String toString()
    {
        return label;
    }
}
