/*
Problem 37: Range Sum Query - Immutable  [Arrays & Hashing | Easy]
LeetCode: 303 - https://leetcode.com/problems/range-sum-query-immutable/

--- PROBLEM STATEMENT ---
Given an integer array nums, implement a class NumArray that supports the operation
sumRange(left, right): return the sum of the elements between indices left and right
inclusive (i.e. nums[left] + nums[left+1] + ... + nums[right]). The array is immutable
(it never changes) and sumRange will be called many times.

Constraints:
  1 <= nums.length <= 10^4
  -10^5 <= nums[i] <= 10^5
  0 <= left <= right < nums.length
  Up to 10^4 calls to sumRange.

Example:
  Input:  NumArray([-2, 0, 3, -5, 2, -1]); sumRange(0,2); sumRange(2,5); sumRange(0,5)
  Output: 1, -1, -3
  (sum of [-2,0,3]=1; sum of [3,-5,2,-1]=-1; sum of whole array=-3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to store the array as-is and, on every sumRange(left, right) call,
loop from left to right adding each element. That is simple but each query costs O(n) time,
and since sumRange may be called up to 10^4 times on an array of up to 10^4 elements, we
do O(n) work per query repeatedly. Total cost is O(q * n) which is wasteful because we
recompute overlapping sums again and again. Space is O(1) extra.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the array is immutable, so I can precompute a prefix-sum array once
in the constructor. prefix[i] holds the sum of the first i elements (prefix[0] = 0). Then any
range sum is just prefix[right+1] - prefix[left], computed in O(1) per query. I pay O(n)
preprocessing up front and every query becomes constant time, which is ideal when there are
many queries.
*/

class RangeSumQueryImmutable {
    // prefix[i] = sum of nums[0..i-1]; length is n+1 so prefix[0] is the empty-sum 0.
    private final int[] prefix;

    RangeSumQueryImmutable(int[] nums) {
        prefix = new int[nums.length + 1];        // one extra slot for the leading 0
        for (int i = 0; i < nums.length; i++) {
            // running total: each prefix slot accumulates the previous total + current value
            prefix[i + 1] = prefix[i] + nums[i];
        }
    }

    // Sum of nums[left..right] inclusive = (sum of first right+1 elems) - (sum of first left elems)
    public int sumRange(int left, int right) {
        return prefix[right + 1] - prefix[left];
    }

    public static void main(String[] args) {
        RangeSumQueryImmutable na = new RangeSumQueryImmutable(new int[]{-2, 0, 3, -5, 2, -1});
        System.out.println(na.sumRange(0, 2)); // expected 1
        System.out.println(na.sumRange(2, 5)); // expected -1
        System.out.println(na.sumRange(0, 5)); // expected -3
    }
}

/* COMPLEXITY: Time O(n) build, O(1) per query, Space O(n).  TIPS/GOTCHAS: Size the prefix
   array n+1 and offset by one (prefix[right+1] - prefix[left]) to avoid off-by-one bugs. */
