package com.mixologyadvisor;

public enum Aga
{
    HUASCA("Huasca", 20),
    IRIT_LEAF("Irit leaf", 30),
    CADANTINE("Cadantine", 34),
    LANTADYME("Lantadyme", 40),
    DWARF_WEED("Dwarf weed", 42),
    TORSTOL("Torstol", 44);

    final String label;
    final int value;
    Aga(String label, int value)
    {
        this.label = label;
        this.value = value;
    }
    @Override public String toString()
    {
        return label;
    }
}
