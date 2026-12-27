/*
Problem 15: Minimum Time To Make Rope Colorful  [Two Pointers | Medium]
LeetCode: 1578 - https://leetcode.com/problems/minimum-time-to-make-rope-colorful/

--- PROBLEM STATEMENT ---
Alice has n balloons arranged on a rope. You are given a string colors where colors[i] is the
color of the i-th balloon. Alice wants the rope to be COLORFUL: there should not be two
CONSECUTIVE balloons of the same color. Bob can remove balloons. You are given an integer array
neededTime where neededTime[i] is the time (in seconds) it takes Bob to remove the i-th balloon.
Return the MINIMUM time Bob needs to make the rope colorful.

Key constraints:
  - n == colors.length == neededTime.length
  - 1 <= n <= 10^5
  - 1 <= neededTime[i] <= 10^4
  - colors contains only lowercase English letters.

Example:
  Input:  colors = "aabaa", neededTime = [1,2,3,4,1]
  Output: 2
  Explanation: First run "aa" = times [1,2] -> keep the 2, delete the 1 (cost 1). Last run "aa"
  = times [4,1] -> keep the 4, delete the 1 (cost 1). Total = 1 + 1 = 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is, for every maximal run of equal-color balloons, to try every subset to delete
down to a single balloon and pick the cheapest combination. Enumerating subsets within a run is
exponential in the run length. We clearly only ever need to KEEP one balloon per run, so we can
reason locally and greedily instead of enumerating subsets.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: within any group of consecutive same-color balloons we must keep exactly ONE and
delete the rest; to minimize cost we KEEP the most expensive one and delete the others. Using two
pointers, I scan groups: for each run I track the running sum of removal times and the max single
time in the run, then add (sum - max) to the answer (delete everything except the priciest). A
clean one-pass variant: walk adjacent pairs; whenever colors[i] == colors[i-1], delete the cheaper
of the two and "carry forward" the more expensive as the survivor. O(n) time, O(1) space.
*/

class MinimumTimeToMakeRopeColorful {

    public int minCost(String colors, int[] neededTime) {
        int total = 0;
        int i = 0, n = colors.length();
        // two pointers: i marks the start of a run, j scans to its end
        while (i < n) {
            char c = colors.charAt(i);
            int sum = 0;       // total removal time in this run
            int max = 0;       // max single removal time in this run (the one we keep)
            int j = i;
            while (j < n && colors.charAt(j) == c) {   // extend run of identical color
                sum += neededTime[j];
                max = Math.max(max, neededTime[j]);
                j++;
            }
            // keep the most expensive balloon, delete the rest -> add (sum - max)
            total += sum - max;
            i = j;                                     // jump to next run
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumTimeToMakeRopeColorful sol = new MinimumTimeToMakeRopeColorful();

        System.out.println(sol.minCost("abaac", new int[]{1, 2, 3, 4, 5})); // 3
        System.out.println(sol.minCost("abc",   new int[]{1, 2, 3}));       // 0
        System.out.println(sol.minCost("aabaa", new int[]{1, 2, 3, 4, 1})); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Per same-color run, delete all but the costliest -> add (runSum - runMax). Only
   CONSECUTIVE duplicates matter; identical colors separated by another color are fine. */
