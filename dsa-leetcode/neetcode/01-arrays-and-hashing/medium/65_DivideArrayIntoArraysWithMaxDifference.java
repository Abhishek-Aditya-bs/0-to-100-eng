/*
Problem 65: Divide Array Into Arrays With Max Difference  [Arrays & Hashing | Medium]
LeetCode: 2966 - https://leetcode.com/problems/divide-array-into-arrays-with-max-difference/

--- PROBLEM STATEMENT ---
You are given an integer array nums of size n (n divisible by 3) and a positive integer k.
Divide nums into n/3 arrays each of size 3 such that the difference between ANY two elements in
one array is <= k. Return such a 2D array, or an empty array if it is impossible. Any valid
answer is accepted.
Constraints: n % 3 == 0; 1 <= n <= 10^5; 1 <= nums[i], k <= 10^5.

Worked example:
    Input:  nums = [1,3,4,8,7,9,3,5,1], k = 2
    Output: [[1,1,3],[3,4,5],[7,8,9]]
    (each triple has max-min <= 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try to group the numbers by exploring different partitions of the array into triples and check
each triple's max-min against k. The number of ways to partition into groups of three is
combinatorially huge, so brute-forcing partitions is exponential and infeasible. We need a
greedy ordering argument.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the array. The numbers closest in value must be grouped together, so the optimal grouping is
simply consecutive triples of the sorted array: indices [0,1,2], [3,4,5], and so on. Within each
sorted triple the max-min equals (third - first), so I only need to check that nums[i+2]-nums[i]<=k
for each group start i. If any group fails, the whole thing is impossible -> return empty.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class DivideArrayIntoArraysWithMaxDifference {

    public int[][] divideArray(int[] nums, int k) {
        Arrays.sort(nums); // bring close values adjacent
        List<int[]> groups = new ArrayList<>();

        for (int i = 0; i < nums.length; i += 3) {
            // in a sorted triple, the spread is last - first
            if (nums[i + 2] - nums[i] > k) {
                return new int[0][]; // impossible -> empty answer
            }
            groups.add(new int[]{nums[i], nums[i + 1], nums[i + 2]});
        }
        return groups.toArray(new int[0][]);
    }

    public static void main(String[] args) {
        DivideArrayIntoArraysWithMaxDifference s = new DivideArrayIntoArraysWithMaxDifference();
        System.out.println(Arrays.deepToString(s.divideArray(new int[]{1, 3, 4, 8, 7, 9, 3, 5, 1}, 2)));
        // [[1, 1, 3], [3, 4, 5], [7, 8, 9]]
        System.out.println(Arrays.deepToString(s.divideArray(new int[]{1, 3, 3, 8, 5, 3, 9, 1, 13}, 2)));
        // [] (impossible)
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(n) for the output (O(1) extra).
   TIPS/GOTCHAS: Greedy-after-sort is correct because any valid grouping can be rearranged into
   consecutive sorted triples without increasing any spread. Only check first vs third per triple. */
