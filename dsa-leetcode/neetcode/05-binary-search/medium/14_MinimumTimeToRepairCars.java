/*
Problem 14: Minimum Time to Repair Cars  [Binary Search | Medium]
LeetCode: 2594 - https://leetcode.com/problems/minimum-time-to-repair-cars/

--- PROBLEM STATEMENT ---
You are given an integer array ranks representing the ranks of some mechanics. ranks[i] is the
rank of the i-th mechanic. A mechanic with rank r can repair n cars in r * n^2 minutes. You are
also given an integer cars (total cars to repair). All mechanics can work simultaneously.
Return the minimum time taken to repair all the cars.
Constraints: 1 <= ranks.length <= 1e5, 1 <= ranks[i] <= 100, 1 <= cars <= 1e6.

Example:
  Input: ranks = [4,2,3,1], cars = 10
  Output: 16
  Explanation: In 16 minutes the mechanics can repair: rank4 -> 2 cars (4*4=16),
               rank2 -> 2 cars (2*4=8), rank3 -> 2 cars (3*4=12), rank1 -> 4 cars (1*16=16).
               Total = 2+2+2+4 = 10 cars. No smaller time fits all 10.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try each candidate time t = 1, 2, 3, ... and for each compute how many cars
all mechanics can finish within t, stopping at the first t that covers all the cars. For a given t
a mechanic of rank r can do floor(sqrt(t / r)) cars. Scanning t linearly up to the worst-case time
(minRank * cars^2, which is enormous) makes this far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of cars repairable within time t is monotonically non-decreasing in t, so binary search
on t over [1, minRank * cars^2] (the slowest case: best mechanic alone does all cars). For a
candidate t, each mechanic of rank r can repair floor(sqrt(t / r)) cars; sum across mechanics. If
the sum >= cars, t is feasible — try smaller; else try larger. Group identical ranks (ranks <= 100)
to speed the feasibility check. Runtime O(R log(maxTime)) where R is distinct ranks.
*/

class MinimumTimeToRepairCars {

    public long repairCars(int[] ranks, int cars) {
        // Count occurrences of each rank (1..100) to make feasibility O(100) per check
        long[] rankCount = new long[101];
        int minRank = Integer.MAX_VALUE;
        for (int r : ranks) {
            rankCount[r]++;
            minRank = Math.min(minRank, r);
        }
        long lo = 1;                                   // at least 1 minute
        long hi = (long) minRank * cars * cars;        // best mechanic does ALL cars alone
        while (lo < hi) {                              // binary search on the time
            long mid = lo + (hi - lo) / 2;
            if (carsRepairable(rankCount, mid) >= cars) {
                hi = mid;                              // enough -> try less time
            } else {
                lo = mid + 1;                          // not enough -> need more time
            }
        }
        return lo;
    }

    // Total cars all mechanics can repair within `time` minutes
    private long carsRepairable(long[] rankCount, long time) {
        long total = 0;
        for (int r = 1; r <= 100; r++) {
            if (rankCount[r] == 0) continue;
            long perMechanic = (long) Math.sqrt((double) time / r); // floor(sqrt(t/r))
            total += perMechanic * rankCount[r];
            if (total >= Integer.MAX_VALUE) return total;           // early stop, avoid waste
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumTimeToRepairCars s = new MinimumTimeToRepairCars();
        System.out.println(s.repairCars(new int[]{4, 2, 3, 1}, 10)); // 16
        System.out.println(s.repairCars(new int[]{5, 1, 8}, 6));     // 16
    }
}

/* COMPLEXITY: Time O(R log(maxTime)) with R <= 100 distinct ranks, Space O(1) (fixed 101 array).
   TIPS/GOTCHAS: hi can be ~1e14, use long everywhere. Math.sqrt floor can be off by one near
   perfect squares for huge values — if worried, verify with (perMechanic+1)^2*r <= time. */
