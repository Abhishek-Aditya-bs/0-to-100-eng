/*
Problem 07: Number of Flowers in Full Bloom  [Heap / Priority Queue | Hard]
LeetCode: 2251 - https://leetcode.com/problems/number-of-flowers-in-full-bloom/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 2D integer array flowers, where flowers[i] = [start_i,
end_i] means the ith flower is in full bloom from start_i to end_i (inclusive).
You are also given a 0-indexed integer array people of size n, where people[i] is
the time the ith person arrives. Return an integer array answer of size n where
answer[i] is the number of flowers in full bloom when person i arrives.

Key constraints:
  - 1 <= flowers.length <= 5 * 10^4, flowers[i].length == 2.
  - 1 <= start_i <= end_i <= 10^9.
  - 1 <= people.length <= 5 * 10^4, 1 <= people[i] <= 10^9.

Worked example:
  Input:  flowers = [[1,6],[3,7],[9,12],[4,13]], people = [2,3,7,11]
  Output: [1,2,2,2]
  Explanation: at t=2 only flower [1,6] blooms -> 1; at t=3, [1,6] and [3,7] -> 2; etc.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each person's arrival time, scan all flowers and count how many satisfy
start <= time <= end. With P people and F flowers that's O(P*F) ~ 2.5*10^9 in the
worst case, which times out. No heap/sorting trick is used; it just checks every
pair directly.

--- OPTIMAL (how I'd explain it in an interview) ---
A flower is in bloom at time t if it has started (start <= t) and not yet ended
(end < t means wilted). So count(t) = (#starts <= t) - (#ends < t). Build two sorted
arrays of all starts and all ends. For each person time t, binary search the number
of starts <= t and subtract the number of ends < t (i.e. ends <= t-1). The difference
is the blooming count. Sorting is O((F+P) log F) and each query is O(log F). (A heap/
sweep-line variant also works by sorting events and people together.)
*/

import java.util.Arrays;

class NumberOfFlowersInFullBloom {

    public int[] fullBloomFlowers(int[][] flowers, int[] people) {
        int f = flowers.length;
        int[] starts = new int[f];
        int[] ends = new int[f];
        for (int i = 0; i < f; i++) {
            starts[i] = flowers[i][0];
            ends[i] = flowers[i][1];
        }
        // Sort start and end times independently for binary search.
        Arrays.sort(starts);
        Arrays.sort(ends);

        int[] answer = new int[people.length];
        for (int i = 0; i < people.length; i++) {
            int t = people[i];
            // # flowers already started blooming by time t (start <= t).
            int started = upperBound(starts, t);
            // # flowers already wilted by time t (end < t  <=>  end <= t-1).
            int wilted = upperBound(ends, t - 1);
            answer[i] = started - wilted; // currently blooming
        }
        return answer;
    }

    // Returns the count of elements in sorted arr that are <= target.
    private int upperBound(int[] arr, int target) {
        int lo = 0, hi = arr.length; // search for first index > target
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (arr[mid] <= target) lo = mid + 1;
            else hi = mid;
        }
        return lo; // == number of elements <= target
    }

    public static void main(String[] args) {
        NumberOfFlowersInFullBloom sol = new NumberOfFlowersInFullBloom();
        System.out.println(Arrays.toString(sol.fullBloomFlowers(
                new int[][]{{1, 6}, {3, 7}, {9, 12}, {4, 13}},
                new int[]{2, 3, 7, 11}))); // [1, 2, 2, 2]
        System.out.println(Arrays.toString(sol.fullBloomFlowers(
                new int[][]{{1, 10}, {3, 3}},
                new int[]{3, 3, 2}))); // [2, 2, 1]
    }
}

/* COMPLEXITY: Time O((F + P) log F), Space O(F).
   TIPS/GOTCHAS: Bloom is INCLUSIVE on both ends, so "wilted by t" uses end < t,
   i.e. count of ends <= t-1. blooming = startsUpTo(t) - endsBefore(t). */
