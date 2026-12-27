/*
Problem 36: Subarray Sums Divisible by K  [Arrays & Hashing | Medium]
LeetCode: 974 - https://leetcode.com/problems/subarray-sums-divisible-by-k/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return the number of non-empty subarrays
that have a sum divisible by k. A subarray is a contiguous part of the array.

Constraints:
- 1 <= nums.length <= 3*10^4
- -10^4 <= nums[i] <= 10^4
- 2 <= k <= 10^4

Example:
Input:  nums = [4,5,0,-2,-3,1], k = 5
Output: 7
(The 7 subarrays with sum divisible by 5 include [5], [5,0], [0], [5,0,-2,-3],
 [0,-2,-3], [-2,-3], and [4,5,0,-2,-3,1].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates every subarray with a start and end index, maintains a running
sum, and increments a counter whenever that sum modulo k is zero. Using a running sum keeps
each subarray check O(1), but there are O(n^2) subarrays, giving O(n^2) total. For n up to
3*10^4 that is ~9*10^8 operations and too slow. It is correct but ignores the modular-prefix
relationship that makes the problem linear.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a subarray (i, j] is divisible by k iff prefixSum[j] and prefixSum[i] have the
SAME remainder mod k, because their difference is then a multiple of k. So I track the count
of each prefix-sum remainder in a frequency array of size k (seeded with remainder 0 having
count 1). For each running prefix I normalize the remainder to be non-negative ((r % k + k)
% k), add the number of earlier prefixes with that same remainder, then record it. One O(n)
pass, O(k) space.
*/

class SubarraySumsDivisibleByK {
    public int subarraysDivByK(int[] nums, int k) {
        // remCount[r] = how many prefix sums seen so far have remainder r mod k
        int[] remCount = new int[k];
        remCount[0] = 1; // empty prefix has remainder 0

        int sum = 0, count = 0;
        for (int num : nums) {
            sum += num;
            int rem = ((sum % k) + k) % k;   // normalize to [0, k) to handle negatives
            count += remCount[rem];          // every earlier prefix with same remainder forms a divisible subarray
            remCount[rem]++;                 // record this remainder
        }
        return count;
    }

    public static void main(String[] args) {
        SubarraySumsDivisibleByK sol = new SubarraySumsDivisibleByK();
        System.out.println(sol.subarraysDivByK(new int[]{4, 5, 0, -2, -3, 1}, 5)); // expected 7
        System.out.println(sol.subarraysDivByK(new int[]{5}, 9));                  // expected 0
        System.out.println(sol.subarraysDivByK(new int[]{-1, 2, 9}, 2));           // expected 2
    }
}

/* COMPLEXITY: Time O(n), Space O(k).
   TIPS/GOTCHAS: Java's % can return negatives, so normalize with ((sum%k)+k)%k. Seed
   remainder 0 with count 1 to count subarrays that are themselves divisible by k. */
