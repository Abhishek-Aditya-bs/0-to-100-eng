/*
Problem 07: Maximum XOR for Each Query  [Bit Manipulation | Medium]
LeetCode: 1829 - https://leetcode.com/problems/maximum-xor-for-each-query/

--- PROBLEM STATEMENT ---
You are given a sorted array nums of n non-negative integers and an integer maximumBit.
You want to perform the following query n times:
  1. Find a non-negative integer k < 2^maximumBit that maximizes
     nums[0] XOR nums[1] XOR ... XOR nums[n-1] XOR k (over the current array). k is that query's answer.
  2. Remove the last element from the current nums.
Return an array answer where answer[i] is the answer to the i-th query.

Constraints:
  nums.length == n,  1 <= n <= 10^5
  1 <= maximumBit <= 20
  0 <= nums[i] < 2^maximumBit
  nums is sorted in ascending order.

Example:
  Input:  nums = [0,1,1,3], maximumBit = 2
  Output: [0,3,2,3]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each of the n queries, recompute the XOR of the current array, then try every candidate
k from 0 to 2^maximumBit - 1 to find the one maximizing (xor ^ k). That is roughly
O(n * (n + 2^maximumBit)) - the array re-XOR is O(n) per query and the k-search adds the full
value range each time. With n up to 1e5 this blows up. We can both maintain the XOR
incrementally and pick k in O(1).

--- OPTIMAL (how I'd explain it in an interview) ---
To maximize xor ^ k under k < 2^maximumBit, set every bit of the result to 1: the best k is
the bitwise complement of xor restricted to maximumBit bits, i.e. k = xor ^ mask where
mask = 2^maximumBit - 1. This is valid since xor itself fits in maximumBit bits. Maintain the
running XOR of the whole current array; the i-th answer is curXor ^ mask, then peel off the
last element with curXor ^= nums[n-1-i]. Answers come out in query order. O(n) time, O(1) extra.
*/

class MaximumXORForEachQuery {
    public int[] getMaximumXor(int[] nums, int maximumBit) {
        int n = nums.length;
        int mask = (1 << maximumBit) - 1; // all maximumBit bits set: the value we want to reach

        int xor = 0;
        for (int v : nums) xor ^= v; // XOR of the full array

        int[] ans = new int[n];
        for (int i = 0; i < n; i++) {
            // Best k flips xor's bits within the maximumBit window -> xor ^ k = mask (all ones).
            ans[i] = xor ^ mask;
            // Remove the current last element for the next (smaller) query.
            xor ^= nums[n - 1 - i];
        }
        return ans;
    }

    public static void main(String[] args) {
        MaximumXORForEachQuery s = new MaximumXORForEachQuery();
        System.out.println(java.util.Arrays.toString(s.getMaximumXor(new int[]{0,1,1,3}, 2))); // [0,3,2,3]
        System.out.println(java.util.Arrays.toString(s.getMaximumXor(new int[]{2,3,4,7}, 3))); // [5,2,6,5]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) beyond the output.
   TIPS/GOTCHAS: k = xor ^ mask is automatically < 2^maximumBit since both operands fit in
   maximumBit bits. Process queries by peeling the array's tail off the running XOR. */
