/*
Problem 01: Missing Ranges  [Intervals | Easy]
LeetCode: 163 - https://leetcode.com/problems/missing-ranges/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an inclusive range [lower, upper] and a sorted unique integer array
nums, where all elements are within the inclusive range. A number x is "missing" if
x is in [lower, upper] and x is NOT in nums. Return the shortest sorted list of
ranges that exactly covers every missing number and includes no element of nums.
Each range is given as [start, end] (inclusive). A single missing number x is [x, x].

Key constraints:
  -10^9 <= lower <= upper <= 10^9
  0 <= nums.length <= 100
  lower <= nums[i] <= upper, all nums unique and sorted ascending.

Worked example:
  Input:  nums = [0, 1, 3, 50, 75], lower = 0, upper = 99
  Output: [[2,2], [4,49], [51,74], [76,99]]
  (2 is missing; 4..49 missing; 51..74 missing; 76..99 missing.)

--- BRUTE FORCE (approach only, NO code) ---
Build a hash set of every integer present in nums. Then walk every value from lower
to upper and, for any value not in the set, accumulate it into contiguous runs,
emitting each run as a [start,end] range. This works but the range can span up to
10^9 values, so iterating value-by-value is O(upper - lower) time and O(n) space for
the set, which is far too slow for the wide bounds even though nums is tiny.

--- OPTIMAL (how I'd explain it in an interview) ---
The array is already sorted and unique, so I never need to look at individual values.
I keep a pointer "next" = the next number I expect to see, starting at lower. For each
num: if num > next there is a gap, so I record [next, num-1]; then I always advance
next to num+1 (every num blocks itself and everything before it). Watch for overflow
when computing num+1 (num can be 10^9) — use long. After the loop, if next <= upper a
final trailing range [next, upper] remains. This is a single O(n) pass over nums.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class MissingRanges {

    public List<List<Integer>> findMissingRanges(int[] nums, int lower, int upper) {
        List<List<Integer>> result = new ArrayList<>();
        // "next" is the smallest value we still expect to encounter. Use long to
        // avoid overflow when we do num + 1 (num can be up to 10^9).
        long next = lower;

        for (int num : nums) {
            // num sits beyond what we expected -> the gap [next, num-1] is all missing.
            if (num > next) {
                result.add(Arrays.asList((int) next, num - 1));
            }
            // Every num (and anything <= it) is now covered; jump past it.
            next = (long) num + 1;
        }

        // Any leftover tail up to upper is one final missing range.
        if (next <= upper) {
            result.add(Arrays.asList((int) next, upper));
        }
        return result;
    }

    public static void main(String[] args) {
        MissingRanges sol = new MissingRanges();

        // Example 1: classic case with gaps on both ends and middle.
        System.out.println(sol.findMissingRanges(new int[]{0, 1, 3, 50, 75}, 0, 99));
        // Expected: [[2, 2], [4, 49], [51, 74], [76, 99]]

        // Example 2: single element equal to the whole range -> nothing missing.
        System.out.println(sol.findMissingRanges(new int[]{-1}, -1, -1));
        // Expected: []
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (output not counted) where n = nums.length.
   TIPS/GOTCHAS: Use long for "next"/num+1 to dodge int overflow near 10^9; remember the
   trailing [next, upper] after the loop and the empty-nums case. */
