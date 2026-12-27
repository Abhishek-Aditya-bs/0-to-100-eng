/*
Problem 76: Sort Array by Increasing Frequency  [Arrays & Hashing | Easy]
LeetCode: 1636 - https://leetcode.com/problems/sort-array-by-increasing-frequency/

--- PROBLEM STATEMENT ---
Given an array of integers nums, sort it in INCREASING order based on the frequency
of the values. If multiple values have the same frequency, sort those values in
DECREASING order. Return the sorted array.

Constraints:
- 1 <= nums.length <= 100
- -100 <= nums[i] <= 100

Example:
Input:  nums = [1,1,2,2,2,3]
Output: [3,1,1,2,2,2]   (freq: 3->1, 1->2, 2->3)
(Tie example: nums = [2,3,1,3,2] -> [1,3,3,2,2]; 2 and 3 both freq 2, larger value 3 first.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The basic idea is to count how often each value occurs, then repeatedly find the
value with the smallest frequency (breaking ties by larger value) and append that
many copies to the output, removing it and repeating. That selection-style approach
is O(d^2) over the number of distinct values plus O(n) to emit, and is clumsy to
implement. It's correct but the comparator-based sort below is cleaner.

--- OPTIMAL (how I'd explain it in an interview) ---
Count frequencies in a map, then sort the elements with a custom comparator: primary
key is frequency ascending, and on a frequency tie the value descending. To use a
comparator easily, box nums into an Integer[]. The comparator does map lookups in
O(1). Sorting dominates at O(n log n). This directly encodes the two-level ordering
rule without manual selection loops.
*/

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

class SortArrayByIncreasingFrequency {

    static int[] frequencySort(int[] nums) {
        Map<Integer, Integer> freq = new HashMap<>();
        for (int v : nums) freq.merge(v, 1, Integer::sum);   // count occurrences

        Integer[] boxed = new Integer[nums.length];          // box so we can use a comparator
        for (int i = 0; i < nums.length; i++) boxed[i] = nums[i];

        // sort by frequency ascending; tie-break by value descending
        Arrays.sort(boxed, (a, b) -> {
            int fa = freq.get(a), fb = freq.get(b);
            if (fa != fb) return fa - fb;                    // less frequent first
            return b - a;                                    // same freq -> larger value first
        });

        int[] result = new int[nums.length];
        for (int i = 0; i < nums.length; i++) result[i] = boxed[i];  // unbox
        return result;
    }

    public static void main(String[] args) {
        System.out.println(Arrays.toString(frequencySort(new int[]{1,1,2,2,2,3}))); // [3, 1, 1, 2, 2, 2]
        System.out.println(Arrays.toString(frequencySort(new int[]{2,3,1,3,2})));   // [1, 3, 3, 2, 2]
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).  TIPS/GOTCHAS: The two-level rule is
   easy to flip -- frequency is ASCENDING but the value tie-break is DESCENDING.
   Must box to Integer[] because primitive int[] can't take a Comparator. */
