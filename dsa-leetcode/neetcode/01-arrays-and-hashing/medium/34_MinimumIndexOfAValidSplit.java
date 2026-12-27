/*
Problem 34: Minimum Index of a Valid Split  [Arrays & Hashing | Medium]
LeetCode: 2780 - https://leetcode.com/problems/minimum-index-of-a-valid-split/

--- PROBLEM STATEMENT ---
An element x of an integer array arr of length m is dominant if freq(x)*2 > m, where
freq(x) is the number of occurrences of x. At most one element can be dominant.
Given a 0-indexed array nums of length n with exactly one dominant element, you may split
nums at index i into nums[0..i] and nums[i+1..n-1]. The split is valid if 0 <= i < n-1 AND
both halves have the SAME dominant element. Return the minimum valid split index, or -1.

Constraints:
- 1 <= nums.length <= 10^5
- 1 <= nums[i] <= 10^9
- nums has exactly one dominant element.

Example:
Input:  nums = [1,2,2,2]
Output: 2
(Split at index 2 -> [1,2,2] and [2]. In the left, 2 appears 2 times (2*2 > 3); in the
 right, 2 appears 1 time (1*2 > 1). Same dominant element, so index 2 is valid and minimal.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach tries every split index i from 0 to n-2. For each split, it re-counts
the frequency of every element in the left half and the right half, then checks whether
both halves share the same dominant element. Recomputing the dominant element from scratch
for each split costs O(n) per index, making the whole thing O(n^2), which is too slow for
n up to 10^5. It is correct but redundant because the counts barely change between splits.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: the whole array has exactly one dominant element, and it is the ONLY value
that could be dominant in any half. So first find that global dominant value (Boyer-Moore
voting or a hash map) and its total count. Then sweep left to right tracking leftCount of
the dominant value seen so far. At each index i, the left half has (i+1) elements and the
right half has (n-i-1); the split is valid when leftCount*2 > (i+1) AND (total-leftCount)*2
> (n-i-1). Return the first such i. This is O(n) time, O(1) space (with voting).
*/

class MinimumIndexOfAValidSplit {
    public int minimumIndex(java.util.List<Integer> nums) {
        int n = nums.size();

        // STEP 1: find the unique dominant value via Boyer-Moore voting
        int candidate = nums.get(0), count = 0;
        for (int x : nums) {
            if (count == 0) candidate = x;
            count += (x == candidate) ? 1 : -1;
        }

        // STEP 2: get the total frequency of that dominant value
        int total = 0;
        for (int x : nums) if (x == candidate) total++;

        // STEP 3: sweep splits, maintaining how many dominant values are on the left
        int leftCount = 0;
        for (int i = 0; i < n - 1; i++) {       // i is the split index (left = nums[0..i])
            if (nums.get(i) == candidate) leftCount++;
            int leftLen = i + 1;
            int rightLen = n - leftLen;
            int rightCount = total - leftCount;
            // dominant in BOTH halves => valid split
            if (leftCount * 2 > leftLen && rightCount * 2 > rightLen) {
                return i;
            }
        }
        return -1;
    }

    public static void main(String[] args) {
        MinimumIndexOfAValidSplit sol = new MinimumIndexOfAValidSplit();
        System.out.println(sol.minimumIndex(java.util.Arrays.asList(1, 2, 2, 2)));                 // expected 2
        System.out.println(sol.minimumIndex(java.util.Arrays.asList(2,1,3,1,1,1,7,1,2,1)));        // expected 4
        System.out.println(sol.minimumIndex(java.util.Arrays.asList(3, 3, 3, 3, 7, 2, 2)));        // expected -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Only the GLOBAL dominant value can dominate either half, so you never need
   per-half re-counting. Use freq*2 > len to avoid integer division rounding bugs. */
