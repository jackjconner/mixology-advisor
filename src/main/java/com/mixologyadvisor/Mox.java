package com.mixologyadvisor;

public enum Mox
{
    GUAM_LEAF("Guam leaf", 10),
    MARRENTILL("Marrentill", 13),
    TARROMIN("Tarromin", 15),
    HARRALANDER("Harralander", 20);

    final String label;
    final int value;
    Mox(String label, int value)
    {
        this.label = label;
        this.value = value;
    }
    @Override public String toString()
    {
        return label;
    }
}
