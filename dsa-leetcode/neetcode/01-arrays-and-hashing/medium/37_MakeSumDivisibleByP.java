/*
Problem 37: Make Sum Divisible by P  [Arrays & Hashing | Medium]
LeetCode: 1590 - https://leetcode.com/problems/make-sum-divisible-by-p/

--- PROBLEM STATEMENT ---
Given an array of positive integers nums, remove the smallest subarray (possibly empty)
such that the sum of the remaining elements is divisible by p. It is NOT allowed to remove
the whole array. Return the length of the smallest subarray to remove, or -1 if impossible.

Constraints:
- 1 <= nums.length <= 10^5
- 1 <= nums[i] <= 10^9
- 1 <= p <= 10^9

Example:
Input:  nums = [3,1,4,2], p = 6
Output: 1
(Total sum = 10, 10 % 6 = 4. Remove [4] -> remaining sum 6 divisible by 6. Length 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach tries removing every possible subarray: for each start and end pair,
compute the remaining sum and check divisibility by p, tracking the shortest valid removal.
With prefix sums each check is O(1), but there are O(n^2) subarrays to test, so it's O(n^2)
time — too slow for n up to 10^5. It also must skip the case of removing the entire array.
Correct but quadratic.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: let need = totalSum % p. If need is 0 we remove nothing (answer 0). Otherwise
we must remove a subarray whose own sum % p equals need. Using prefix sums mod p, a subarray
ending at j and starting after i has remainder (pref[j] - pref[i]) mod p; we want that to
equal need, i.e. pref[i] ≡ (pref[j] - need) mod p. I store the latest index for each prefix
remainder in a HashMap and, at each j, look up the most recent matching prefix to minimize
the removed length. One O(n) pass; ensure we never remove the whole array.
*/

import java.util.*;

class MakeSumDivisibleByP {
    public int minSubarray(int[] nums, int p) {
        int n = nums.length;

        // total sum modulo p; if 0, nothing needs removing
        long total = 0;
        for (int num : nums) total += num;
        int need = (int) (total % p);
        if (need == 0) return 0;

        // map: prefix-remainder -> latest index where it occurred
        Map<Integer, Integer> lastIndex = new HashMap<>();
        lastIndex.put(0, -1); // empty prefix before index 0

        int cur = 0;            // running prefix sum mod p
        int best = n;           // best (shortest) removable length; n means "not found yet"
        for (int i = 0; i < n; i++) {
            cur = (int) ((cur + nums[i]) % p);
            // we want a previous prefix == (cur - need) mod p so the in-between subarray has remainder == need
            int target = ((cur - need) % p + p) % p;
            if (lastIndex.containsKey(target)) {
                best = Math.min(best, i - lastIndex.get(target)); // length of subarray to remove
            }
            lastIndex.put(cur, i); // record/overwrite with latest index for this remainder
        }

        // best == n means the only candidate is removing the whole array, which is disallowed
        return best == n ? -1 : best;
    }

    public static void main(String[] args) {
        MakeSumDivisibleByP sol = new MakeSumDivisibleByP();
        System.out.println(sol.minSubarray(new int[]{3, 1, 4, 2}, 6)); // expected 1
        System.out.println(sol.minSubarray(new int[]{6, 3, 5, 2}, 9)); // expected 2
        System.out.println(sol.minSubarray(new int[]{1, 2, 3}, 3));    // expected 0 (already divisible)
        System.out.println(sol.minSubarray(new int[]{1, 2, 3}, 7));    // expected -1
    }
}

/* COMPLEXITY: Time O(n), Space O(min(n, p)).
   TIPS/GOTCHAS: Use long for the total sum (values up to 10^9). best == n signals "would
   need to remove everything" -> return -1. Storing the LATEST index minimizes removal length. */
