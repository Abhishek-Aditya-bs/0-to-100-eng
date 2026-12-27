/*
Problem 01: Single Number III  [Bit Manipulation | Medium]
LeetCode: 260 - https://leetcode.com/problems/single-number-iii/

--- PROBLEM STATEMENT ---
Given an integer array nums in which exactly two elements appear only once and all
the other elements appear exactly twice, find the two elements that appear only once.
You can return the answer in any order. You must write an algorithm that runs in
linear runtime complexity and uses only constant extra space.

Constraints:
  2 <= nums.length <= 3 * 10^4
  -2^31 <= nums[i] <= 2^31 - 1
  Each integer appears twice except for two integers which appear once.

Example:
  Input:  nums = [1,2,1,3,2,5]
  Output: [3,5]   (or [5,3])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is a HashMap counting occurrences of every number, then return the
two keys whose count is 1. That is O(n) time but O(n) space, which violates the constant
space requirement. Another naive approach sorts the array and scans for elements that
do not pair with a neighbor, costing O(n log n) time. Neither meets the linear-time /
constant-space bar the problem explicitly asks for.

--- OPTIMAL (how I'd explain it in an interview) ---
XOR all numbers together; pairs cancel, leaving xorAll = a ^ b where a and b are the two
unique numbers. Since a != b, xorAll has at least one set bit; isolate the lowest set bit
via xorAll & (-xorAll). That bit differs between a and b, so it partitions all numbers into
two groups. XOR each group separately: each unique number lands in a different group and
all duplicates cancel within their group, yielding a and b. This is O(n) time, O(1) space.
*/

import java.util.Arrays;

class SingleNumberIII {
    public int[] singleNumber(int[] nums) {
        int xorAll = 0;
        // XOR everything; duplicates cancel, leaving a ^ b.
        for (int n : nums) xorAll ^= n;

        // Lowest set bit of (a ^ b): a bit where a and b differ.
        // -xorAll is two's complement; & isolates the rightmost 1.
        int lowBit = xorAll & (-xorAll);

        int a = 0, b = 0;
        for (int n : nums) {
            // Partition by whether the distinguishing bit is set.
            if ((n & lowBit) != 0) a ^= n; // duplicates cancel within group
            else b ^= n;
        }
        return new int[]{a, b};
    }

    public static void main(String[] args) {
        SingleNumberIII s = new SingleNumberIII();
        System.out.println(Arrays.toString(s.singleNumber(new int[]{1,2,1,3,2,5}))); // [3,5] or [5,3]
        System.out.println(Arrays.toString(s.singleNumber(new int[]{-1,0})));         // [-1,0] or [0,-1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: xorAll & (-xorAll) isolates the lowest set bit; works for negatives since
   Java ints are two's complement. Order of returned pair does not matter. */
