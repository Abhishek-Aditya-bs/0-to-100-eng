/*
Problem 72: Count Number of Bad Pairs  [Arrays & Hashing | Medium]
LeetCode: 2364 - https://leetcode.com/problems/count-number-of-bad-pairs/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums. A pair of indices (i, j) is a BAD PAIR if
i < j and j - i != nums[j] - nums[i]. Return the total number of bad pairs in nums.

Constraints:
  1 <= nums.length <= 10^5,  1 <= nums[i] <= 10^9.

Example:
  Input:  nums = [4,1,3,3]
  Output: 5
  Explanation: Total pairs = 6. A pair is GOOD when nums[i]-i == nums[j]-j. Keys (nums[k]-k) are
  [4,0,1,0], so the only matching pair is (1,3) -> 1 good pair. Bad pairs = 6 - 1 = 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach checks every pair (i, j) with i < j and tests the condition
j - i != nums[j] - nums[i], incrementing a counter on each bad pair. With n up to 10^5 there are
~n^2/2 pairs, so this is O(n^2) time and O(1) space — far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Rearrange the GOOD-pair condition j - i == nums[j] - nums[i] into nums[j] - j == nums[i] - i.
So a pair is GOOD iff both indices share the same key value (nums[k] - k). Count good pairs in one
pass: for each index, look up how many earlier indices had the same key (a HashMap frequency table),
add that to goodPairs, then increment the key's count. Finally badPairs = totalPairs - goodPairs where
totalPairs = n*(n-1)/2. Use long to avoid overflow.
*/

import java.util.*;

class CountNumberOfBadPairs {

    static long countBadPairs(int[] nums) {
        long n = nums.length;
        long totalPairs = n * (n - 1) / 2; // all unordered pairs i<j
        long goodPairs = 0;
        // key = nums[k] - k ; value = how many earlier indices produced this key
        Map<Integer, Integer> freq = new HashMap<>();
        for (int i = 0; i < nums.length; i++) {
            int key = nums[i] - i;                       // good-pair invariant
            int seen = freq.getOrDefault(key, 0);        // earlier indices with same key
            goodPairs += seen;                           // each forms a good pair with i
            freq.put(key, seen + 1);                     // record current index's key
        }
        return totalPairs - goodPairs; // everything not good is bad
    }

    public static void main(String[] args) {
        System.out.println(countBadPairs(new int[]{4, 1, 3, 3})); // 5
        System.out.println(countBadPairs(new int[]{1, 2, 3, 4, 5})); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Count GOOD pairs (same nums[i]-i) and subtract
   from total; use long for totalPairs since n^2 overflows int. */
