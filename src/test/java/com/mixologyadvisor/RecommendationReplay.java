package com.mixologyadvisor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import static com.mixologyadvisor.AdvisorConfig.Mode;

/** Test-only decoder. Player input is data, never source code or an expected answer. */
final class RecommendationReplay
{
    final Planner.Input input;
    final int[] stations;
    final String reported;
    final int[] reportedGain;

    RecommendationReplay(String token)
    {
        check(token.length() <= 500 && token.matches("[A-Z0-9_,|-]+"));
        String[] parts = token.split("\\|", -1);
        check(parts.length == 15 && parts[0].equals("MA1"));
        Mode mode = Mode.valueOf(parts[1]);
        Reward reward = Reward.valueOf(parts[2]);
        int level = integer(parts[3], 60, 99);
        int[] need = vector(parts[4], 3, 100000);
        int[] stock = vector(parts[5], 3, Integer.MAX_VALUE);
        int[] board = vector(parts[6], 3, Data.CODE.length - 1);
        stations = vector(parts[7], 3, Live.STATIONS.length - 1);
        int[] flags = vector(parts[8], 6, 28);
        check(flags[0] <= 1 && flags[5] <= 1 && flags[1] <= 7 && flags[2] <= 7);
        check((flags[1] & flags[2]) == 0 && (flags[3] & ~flags[2]) == 0);
        int[] saved = vector(parts[9], Data.CODE.length, 31);
        check(Arrays.stream(saved).sum() <= 31);
        String[] herbs = parts[10].split(",", -1);
        check(herbs.length == 3);
        int[] pace = vector(parts[11], 5, 120);
        check(pace[0] >= 1 && pace[2] >= 1 && pace[2] <= 60 && pace[3] <= 100 && pace[4] <= pace[0]);
        int[] goal = vector(parts[12], 3, 100000);
        Planner.Settings settings = new Planner.Settings(mode, reward, goal[0], goal[1], goal[2],
            Mox.valueOf(herbs[0]), Aga.valueOf(herbs[1]), Lye.valueOf(herbs[2]),
            pace[0], pace[1], pace[2], pace[3], pace[4]);
        check(Arrays.equals(goal, settings.target()) && Planner.sum(need) > 0);
        for (int j = 0; j < 3; j++)
            check(need[j] <= goal[j]);
        input = new Planner.Input(settings, level, need, stock, board, flags[0] == 1, flags[1], flags[2],
            saved, flags[3], flags[4], flags[5] == 1);
        reported = parts[13];
        check(reported.matches("[0-7],(-1|[0-9]),(-1|[0-2]),[01],[0-7],[01]"));
        reportedGain = vector(parts[14], 3, 168);
    }

    private static void check(boolean valid)
    {
        if (!valid)
            throw new IllegalArgumentException("Invalid MA1 board report");
    }

    private static int integer(String text, int min, int max)
    {
        int value = Integer.parseInt(text);
        check(value >= min && value <= max);
        return value;
    }

    private static int[] vector(String text, int count, int max)
    {
        String[] words = text.split(",", -1);
        check(words.length == count);
        return Arrays.stream(words).mapToInt(v -> integer(v, 0, max)).toArray();
    }

    Planner.Action solve()
    {
        return new Planner(input).plan().action;
    }

    public static void main(String[] args) throws Exception
    {
        Path path = Path.of("build/recommendation.txt");
        if (Files.size(path) > 1024)
            throw new IllegalArgumentException("Paste only the MA1 line into build/recommendation.txt");
        RecommendationReplay replay = new RecommendationReplay(Files.readString(path).trim());
        Planner.Action pick = replay.solve();
        System.out.println("Reported " + replay.reported + " gain " + Arrays.toString(replay.reportedGain));
        System.out.println("Current  " + Feedback.decision(pick) + " gain " + Arrays.toString(pick.gain));
        System.out.println((pick.off >= 0 ? "Refresh with " : "Make ") + OptimizerChat.recipes(replay.input.board, pick));
    }
}
