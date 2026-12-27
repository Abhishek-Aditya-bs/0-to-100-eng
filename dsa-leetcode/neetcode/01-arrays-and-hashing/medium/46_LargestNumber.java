/*
Problem 46: Largest Number  [Arrays & Hashing | Medium]
LeetCode: 179 - https://leetcode.com/problems/largest-number/

--- PROBLEM STATEMENT ---
Given a list of non-negative integers nums, arrange them so that they form the largest possible
number, and return it as a STRING (the result can be very large).
Constraints: 1 <= nums.length <= 100; 0 <= nums[i] <= 10^9.
Example: Input nums = [3, 30, 34, 5, 9]  Output "9534330"
  Ordering by the custom rule yields 9, 5, 34, 3, 30 -> "9534330".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every permutation of the numbers, concatenate each permutation into a string, and keep the
lexicographically/numerically largest concatenation. This is guaranteed correct but there are n!
permutations, so for n up to 100 it is completely infeasible. The core difficulty is deciding the
right relative order of two numbers, which permutations brute-force at huge cost.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort the numbers (as strings) with a custom comparator: for two strings a and b, a should come
before b if the concatenation a+b is greater than b+a. This pairwise rule is a total order (it is
transitive) so a normal sort produces the globally optimal arrangement. After sorting descending by
that rule, concatenate everything. One important edge case: if the largest element is "0" (all
zeros), the result is just "0", not "000...". Sorting dominates the cost.
*/

import java.util.Arrays;

class LargestNumber {

    public String largestNumber(int[] nums) {
        // Convert to strings so we can compare by concatenation
        String[] strs = new String[nums.length];
        for (int i = 0; i < nums.length; i++) strs[i] = String.valueOf(nums[i]);

        // Custom order: a before b if (a+b) > (b+a) numerically -> puts the "bigger" prefix first
        Arrays.sort(strs, (a, b) -> (b + a).compareTo(a + b));

        // Edge case: leading element "0" means every number is 0 -> answer is "0"
        if (strs[0].equals("0")) return "0";

        StringBuilder sb = new StringBuilder();
        for (String s : strs) sb.append(s);
        return sb.toString();
    }

    public static void main(String[] args) {
        LargestNumber sol = new LargestNumber();

        System.out.println(sol.largestNumber(new int[]{3, 30, 34, 5, 9})); // "9534330"
        System.out.println(sol.largestNumber(new int[]{10, 2}));            // "210"
        System.out.println(sol.largestNumber(new int[]{0, 0}));             // "0"
    }
}

/* COMPLEXITY: Time O(n log n * k) where k is max string length (comparator concatenates), Space O(n)
   for the string array.  TIPS/GOTCHAS: The all-zeros case must return "0"; compare with concatenation
   (b+a vs a+b), never by numeric value or plain lexicographic order. */
