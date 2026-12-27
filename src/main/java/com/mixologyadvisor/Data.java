package com.mixologyadvisor;

final class Data
{
    static final int MAL = 9;
    static final String[] CODE = {"MMM", "AAA", "LLL", "MMA", "MML", "AAM", "ALA", "MLL", "ALL", "MAL"};
    static final int[] LEVEL = {60, 60, 60, 63, 66, 69, 72, 75, 78, 81};
    static final int[] WEIGHT = {5, 5, 5, 4, 4, 4, 4, 4, 4, 3};
    static final int[][] POINTS = {{20, 0, 0},  {0, 20, 0},  {0, 0, 20},  {20, 10, 0}, {20, 0, 10},
                                   {10, 20, 0}, {0, 20, 10}, {10, 0, 20}, {0, 10, 20}, {20, 20, 20}};
    static final int[][] COST = {{30, 0, 0},  {0, 30, 0},  {0, 0, 30},  {20, 10, 0}, {20, 0, 10},
                                 {10, 20, 0}, {0, 20, 10}, {10, 0, 20}, {0, 10, 20}, {10, 10, 10}};
    // Minimum marginal yield, paste pressure, deficit weighting and digweed reserve.
    static final double[][] POLICIES = {
        {0, 0, 0.5, 0.75},     {0.68, 0.18, 0.8, 0.8}, {0.88, 0.35, 1.5, 0.8},   {1, 0.12, 0.5, 0.9},
        {0.86, 0.75, 1, 0.72}, {0.72, 1.6, 0.7, 0.78}, {0.95, 2.8, 1.3, 0.65},   {1.18, 0.5, 1, 0.8},
        {1.28, 1.3, 0.5, 0.7}, {0.85, 0.38, 2, 0.1},   {1.08, 0.35, 0.65, 0.98}, {0.85, 4, 1, 0.85},
        {0.85, 6, 1, 0.85},    {0.8, 5, 1, 0.9},       {0.92, 4, 0.5, 0.85}};
}
