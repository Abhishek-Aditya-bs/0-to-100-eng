/*
Problem 29: Longest Consecutive Sequence  [Arrays & Hashing | Medium]
LeetCode: 128 - https://leetcode.com/problems/longest-consecutive-sequence/

--- PROBLEM STATEMENT ---
Given an unsorted array of integers `nums`, return the length of the longest
consecutive elements sequence. A consecutive sequence is a run of integers that
follow each other by 1 (e.g. 1,2,3,4). The elements do not need to be adjacent in
the array. You must write an algorithm that runs in O(n) time.

Constraints:
- 0 <= nums.length <= 10^5
- -10^9 <= nums[i] <= 10^9

Example:
  Input:  nums = [100,4,200,1,3,2]
  Output: 4   (the sequence [1,2,3,4] has length 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort the array, then scan once counting the length of consecutive runs while
skipping duplicates. Sorting dominates at O(n log n), which violates the required
O(n) bound. An even more naive idea - for each number repeatedly search for n+1,
n+2,... in the array - is O(n^2) or worse without a hash structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Put all numbers in a hash set for O(1) membership tests. Then iterate the set and
only start counting from a number that is the START of a sequence, i.e. a number
x for which x-1 is NOT in the set. From each such start, walk x, x+1, x+2, ...
while they exist, measuring the run length. Because we only extend from genuine
starts, every element is visited at most twice total, giving O(n) time despite the
nested-looking loop.
*/

import java.util.*;

class LongestConsecutiveSequence {
    public int longestConsecutive(int[] nums) {
        // Hash set gives O(1) lookups and removes duplicates.
        Set<Integer> set = new HashSet<>();
        for (int x : nums) set.add(x);

        int longest = 0;
        for (int x : set) {
            // Only begin a count at the start of a run (x-1 absent) -> avoids O(n^2).
            if (!set.contains(x - 1)) {
                int current = x;
                int length = 1;
                while (set.contains(current + 1)) { // walk the consecutive run upward
                    current++;
                    length++;
                }
                longest = Math.max(longest, length);
            }
        }
        return longest;
    }

    public static void main(String[] args) {
        LongestConsecutiveSequence sol = new LongestConsecutiveSequence();
        System.out.println(sol.longestConsecutive(new int[]{100,4,200,1,3,2}));       // 4
        System.out.println(sol.longestConsecutive(new int[]{0,3,7,2,5,8,4,6,0,1}));    // 9
        System.out.println(sol.longestConsecutive(new int[]{}));                       // 0
    }
}

/* COMPLEXITY: Time O(n) amortized, Space O(n) for the set.
   TIPS/GOTCHAS: Start runs only where x-1 is absent - that's what makes it O(n), not O(n^2). Handle the empty array (return 0). */
